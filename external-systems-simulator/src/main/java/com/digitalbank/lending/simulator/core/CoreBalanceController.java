package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provides the Core Balance contract used by the BFF Dashboard.
 *
 * <p>The controller returns deterministic, read-only account fixtures and
 * records each provider call in the Simulator journal.
 *
 * <p>Journal records contain safe operation details and the correlation ID.
 * They do not contain raw authorization headers or account data.
 */
@RestController
public final class CoreBalanceController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final Map<String, CoreBalanceResponse> FIXTURES = Map.of(
            "ACC-000001",
            new CoreBalanceResponse(
                    "ACC-000001",
                    "A",
                    25_000_000L,
                    27_000_000L,
                    "704",
                    Instant.parse("2026-06-17T10:20:00Z")
            )
    );

    private final SimulatorCallJournalWriter journalWriter;

    public CoreBalanceController(SimulatorCallJournalWriter journalWriter) {
        this.journalWriter = journalWriter;
    }

    /**
     * Returns one account-balance fixture.
     *
     * <p>The endpoint returns {@code 404} when the fixture does not exist and
     * {@code 200} with the active fixture otherwise.
     *
     * @param accountRef the account reference requested by the BFF
     * @param correlationId the correlation ID received from the BFF
     * @return the provider response for the account
     */
    @GetMapping("/simulator/v1/core/accounts/{accountRef}/balances")
    public ResponseEntity<CoreBalanceResponse> getBalance(
            @PathVariable String accountRef,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId
    ) {
        CoreBalanceResponse fixture = FIXTURES.get(accountRef);
        if (fixture == null) {
            record(correlationId, "NOT_FOUND", "account balance not found");
            return ResponseEntity.notFound().build();
        }

        record(correlationId, "SUCCESS", "active account balance returned");
        return ResponseEntity.ok(fixture);
    }

    /**
     * Records one safe Core Balance provider-call result.
     *
     * @param correlationId the correlation ID received from the BFF
     * @param resultStatus the safe provider result category
     * @param detail the safe journal detail
     */
    private void record(UUID correlationId, String resultStatus, String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CORE_BALANCE_GET",
                correlationId,
                null,
                resultStatus,
                detail
        ));
    }
}
