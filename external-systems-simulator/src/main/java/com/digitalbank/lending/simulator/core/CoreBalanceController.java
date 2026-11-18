package com.digitalbank.lending.simulator.core;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Core Balance provider endpoint used by the BFF Dashboard. It returns read-only fixtures,
 * applies the {@code CORE_BALANCE_UNAVAILABLE} profile and journals each call. Journal records
 * hold no authorization header or account data.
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
    private final SimulatorFaultProfileService faultProfileService;

    public CoreBalanceController(
            SimulatorCallJournalWriter journalWriter,
            SimulatorFaultProfileService faultProfileService
    ) {
        this.journalWriter = journalWriter;
        this.faultProfileService = faultProfileService;
    }

    @GetMapping("/simulator/v1/core/accounts/{accountRef}/balances")
    public ResponseEntity<CoreBalanceResponse> getBalance(
            @PathVariable String accountRef,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId
    ) {
        if (isCoreBalanceUnavailable()) {
            record(
                    correlationId,
                    "UNAVAILABLE",
                    "core balance unavailable fault profile active"
            );
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }

        CoreBalanceResponse fixture = FIXTURES.get(accountRef);
        if (fixture == null) {
            record(correlationId, "NOT_FOUND", "account balance not found");
            return ResponseEntity.notFound().build();
        }

        record(correlationId, "SUCCESS", "active account balance returned");
        return ResponseEntity.ok(fixture);
    }

    private boolean isCoreBalanceUnavailable() {
        return faultProfileService.show().activeProfile()
                == SimulatorFaultProfile.CORE_BALANCE_UNAVAILABLE;
    }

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
