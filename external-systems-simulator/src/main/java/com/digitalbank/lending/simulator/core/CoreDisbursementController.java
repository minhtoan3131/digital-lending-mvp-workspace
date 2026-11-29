package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionOutcomeWriter;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionStore;
import java.time.Clock;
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
    private final Clock clock;

    public CoreDisbursementController(
            CoreTransactionStore store,
            CoreTransactionOutcomeWriter outcomeWriter,
            SimulatorCallJournalWriter journalWriter,
            Clock clock) {
        this.store = store;
        this.outcomeWriter = outcomeWriter;
        this.journalWriter = journalWriter;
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
        CoreTransaction transaction = findOrBook(request, correlationId);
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

    private CoreTransaction findOrBook(CoreDisbursementRequest request, UUID correlationId) {
        Optional<CoreTransaction> stored =
                store.findByClientTransactionRef(request.clientTransactionRef());
        if (stored.isPresent()) {
            journalReplayed(stored.get(), correlationId);
            return stored.get();
        }

        // The writer saves the transaction and the journal entry in one transaction. If another
        // call saved first, it returns that stored transaction and writes REPLAYED itself.
        return outcomeWriter.record(newTransaction(request), correlationId);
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

    private void journalReplayed(CoreTransaction transaction, UUID correlationId) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CORE_POST",
                correlationId,
                transaction.clientTransactionRef().toString(),
                "REPLAYED",
                "Stored core transaction was returned"));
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
}
