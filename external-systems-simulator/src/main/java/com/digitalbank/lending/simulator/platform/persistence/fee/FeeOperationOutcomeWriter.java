package com.digitalbank.lending.simulator.platform.persistence.fee;

import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a fee collection result and its journal entry in one transaction. If the journal write
 * fails, the result is rolled back too.
 *
 * <p>The result is saved once for each fee operation ID. If a result already exists, this class
 * keeps it, writes a {@code REPLAYED} journal entry and returns the stored result. The caller
 * must answer from the returned result, never from its own.</p>
 *
 * <p>It is a separate bean on purpose. Callers must go through the Spring proxy, so the commit
 * finishes before {@link #record(FeeOperationOutcome, UUID)} returns.</p>
 */
@Service
public class FeeOperationOutcomeWriter {

    private static final String CALL_NAME = "FEE_COLLECT";

    private final FeeOperationStore store;
    private final SimulatorCallJournalWriter journalWriter;

    public FeeOperationOutcomeWriter(
            FeeOperationStore store,
            SimulatorCallJournalWriter journalWriter
    ) {
        this.store = store;
        this.journalWriter = journalWriter;
    }

    @Transactional
    public FeeOperationOutcome record(FeeOperationOutcome outcome, UUID correlationId) {
        if (store.insertIfAbsent(outcome)) {
            journal(outcome, correlationId, newResultStatus(outcome), newResultDetail(outcome));
            return outcome;
        }

        FeeOperationOutcome stored = store.findByFeeOperationId(outcome.feeOperationId())
                .orElseThrow(() -> new IllegalStateException(
                        "Fee operation result is missing after a conflict"));
        journal(stored, correlationId, "REPLAYED", "Stored fee result was returned");
        return stored;
    }

    private void journal(
            FeeOperationOutcome outcome,
            UUID correlationId,
            String resultStatus,
            String detail
    ) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                CALL_NAME,
                correlationId,
                outcome.feeOperationId().toString(),
                resultStatus,
                detail
        ));
    }

    private static String newResultStatus(FeeOperationOutcome outcome) {
        return switch (outcome.outcome()) {
            case COLLECTED -> "SUCCESS";
            case DECLINED -> "BUSINESS_REJECTED";
        };
    }

    private static String newResultDetail(FeeOperationOutcome outcome) {
        return switch (outcome.outcome()) {
            case COLLECTED -> "Fee was collected";
            case DECLINED -> "Fee was declined";
        };
    }
}
