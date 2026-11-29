package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionOutcomeWriter;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionStore;
import com.digitalbank.lending.simulator.platform.runtime.SimulatorCoreProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Core transaction endpoints. A transfer is booked once for each client transaction reference.
 * A repeated reference gets the first stored transaction, even when the amount is different. A
 * caller can also ask for a booked transaction by its reference.
 *
 * <p>When {@code CORE_UNKNOWN_OUTCOME} is active, a transfer is saved first and answered late.
 * The caller can time out although Core booked the transfer. The status read is never late.</p>
 *
 * <p>The security filter checks the caller and the scope before this controller runs.</p>
 */
@RestController
public final class CoreDisbursementController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final String HOST_TRANSACTION_ID_PREFIX = "CORE-";
    private static final int HOST_TRANSACTION_ID_HEX_LENGTH = 16;

    private final CoreTransactionStore store;
    private final CoreTransactionOutcomeWriter outcomeWriter;
    private final SimulatorCallJournalWriter journalWriter;
    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorCoreProperties properties;
    private final Clock clock;

    public CoreDisbursementController(
            CoreTransactionStore store,
            CoreTransactionOutcomeWriter outcomeWriter,
            SimulatorCallJournalWriter journalWriter,
            SimulatorFaultProfileService faultProfileService,
            SimulatorCoreProperties properties,
            Clock clock) {
        this.store = store;
        this.outcomeWriter = outcomeWriter;
        this.journalWriter = journalWriter;
        this.faultProfileService = faultProfileService;
        this.properties = properties;
        this.clock = clock;
    }

    @PostMapping(
            path = "/simulator/v1/core/transactions",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<CoreDisbursementResponse> disburse(
            @RequestBody CoreDisbursementRequest request,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId) {
        // Read the profile once, so the journal and the delay always agree.
        boolean unknownOutcome = isUnknownOutcomeActive();
        CoreTransaction transaction = findOrBook(request, correlationId, unknownOutcome);
        // The transaction is committed here. Never wait inside a database transaction.
        if (unknownOutcome) {
            delay(properties.unknownOutcomeDelay());
        }
        return ResponseEntity.ok(CoreDisbursementResponse.from(transaction));
    }

    /**
     * Returns the booked transaction of this reference. It never books or changes a transaction.
     * Each accepted call writes one journal entry.
     */
    @GetMapping(
            path = "/simulator/v1/core/transactions/{clientTransactionRef}",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<Object> findTransaction(
            @PathVariable UUID clientTransactionRef,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId) {
        Optional<CoreTransaction> stored = store.findByClientTransactionRef(clientTransactionRef);
        if (stored.isEmpty()) {
            journalStatusRead(clientTransactionRef, correlationId,
                    "NOT_FOUND", "Core transaction was not found");
            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(CoreProviderErrorResponse.transactionNotFound());
        }

        journalStatusRead(clientTransactionRef, correlationId,
                "SUCCESS", "Stored core transaction was returned");
        return ResponseEntity.ok(CoreDisbursementResponse.from(stored.get()));
    }

    private boolean isUnknownOutcomeActive() {
        return faultProfileService.show().activeProfile()
                == SimulatorFaultProfile.CORE_UNKNOWN_OUTCOME;
    }

    private CoreTransaction findOrBook(
            CoreDisbursementRequest request,
            UUID correlationId,
            boolean unknownOutcome) {
        Optional<CoreTransaction> stored =
                store.findByClientTransactionRef(request.clientTransactionRef());
        if (stored.isPresent()) {
            journalReplayed(stored.get(), correlationId, unknownOutcome);
            return stored.get();
        }

        // The writer saves the transaction and the journal entry in one transaction. If another
        // call saved first, it returns that stored transaction and writes REPLAYED itself.
        return outcomeWriter.record(newTransaction(request), correlationId, unknownOutcome);
    }

    private CoreTransaction newTransaction(CoreDisbursementRequest request) {
        // The database keeps microseconds. Cut the time here, so a repeated call returns the same
        // bookedAt as the first call.
        Instant bookedAt = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        return new CoreTransaction(
                request.clientTransactionRef(),
                newHostTransactionId(),
                CoreTransaction.Status.BOOKED,
                request.transactionAmount(),
                request.currencyCode(),
                bookedAt);
    }

    private static String newHostTransactionId() {
        String hex = UUID.randomUUID().toString().replace("-", "");
        return HOST_TRANSACTION_ID_PREFIX + hex.substring(0, HOST_TRANSACTION_ID_HEX_LENGTH);
    }

    private void journalReplayed(
            CoreTransaction transaction,
            UUID correlationId,
            boolean unknownOutcome) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CORE_POST",
                correlationId,
                transaction.clientTransactionRef().toString(),
                "REPLAYED",
                CoreTransactionOutcomeWriter.journalDetail(
                        "Stored core transaction was returned", unknownOutcome)
        ));
    }

    private void journalStatusRead(
            UUID clientTransactionRef,
            UUID correlationId,
            String resultStatus,
            String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CORE_STATUS_GET",
                correlationId,
                clientTransactionRef.toString(),
                resultStatus,
                detail
        ));
    }

    private static void delay(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "The unknown outcome delay was interrupted", exception);
        }
    }
}
