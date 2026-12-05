package com.digitalbank.lending.simulator.platform.persistence.core;

import com.digitalbank.lending.simulator.core.CoreTransaction;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a core transaction and its journal entry in one transaction. If the journal write
 * fails, the transaction is rolled back too. A new booking writes {@code SUCCESS} and a new
 * rejection writes {@code REJECTED}, both under {@code CORE_POST}.
 *
 * <p>If a transaction with the same reference already exists, it is kept and returned, and a
 * {@code REPLAYED} entry is written. The caller must answer from the returned transaction.
 * Callers must use the Spring proxy, so the commit ends before {@code record} returns.</p>
 */
@Service
public class CoreTransactionOutcomeWriter {

    private static final String CALL_NAME = "CORE_POST";

    private final CoreTransactionStore store;
    private final SimulatorCallJournalWriter journalWriter;

    public CoreTransactionOutcomeWriter(
            CoreTransactionStore store,
            SimulatorCallJournalWriter journalWriter
    ) {
        this.store = store;
        this.journalWriter = journalWriter;
    }

    /**
     * Adds the fault profile name to a journal detail when the unknown outcome fault is active.
     */
    public static String journalDetail(String detail, boolean unknownOutcome) {
        if (!unknownOutcome) {
            return detail;
        }
        return detail + " (" + SimulatorFaultProfile.CORE_UNKNOWN_OUTCOME.name() + ")";
    }

    /**
     * @param unknownOutcome true changes only the journal detail, not the stored transaction
     */
    @Transactional
    public CoreTransaction record(
            CoreTransaction transaction,
            UUID correlationId,
            boolean unknownOutcome) {
        if (store.insertIfAbsent(transaction)) {
            switch (transaction.status()) {
                case BOOKED -> journal(transaction, correlationId, "SUCCESS",
                        journalDetail("Core transaction was booked", unknownOutcome));
                case REJECTED -> journal(transaction, correlationId, "REJECTED",
                        "Core transaction was rejected");
            }
            return transaction;
        }

        CoreTransaction stored = store.findByClientTransactionRef(transaction.clientTransactionRef())
                .orElseThrow(() -> new IllegalStateException(
                        "Core transaction is missing after a conflict"));
        journal(stored, correlationId, "REPLAYED",
                journalDetail("Stored core transaction was returned", unknownOutcome));
        return stored;
    }

    private void journal(
            CoreTransaction transaction,
            UUID correlationId,
            String resultStatus,
            String detail
    ) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                CALL_NAME,
                correlationId,
                transaction.clientTransactionRef().toString(),
                resultStatus,
                detail
        ));
    }
}
