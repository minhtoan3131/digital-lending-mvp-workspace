package com.digitalbank.lending.simulator.platform.persistence.core;

import com.digitalbank.lending.simulator.core.CoreTransaction;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a core transaction and its journal entry in one transaction. If the journal write
 * fails, the transaction is rolled back too.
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

    @Transactional
    public CoreTransaction record(CoreTransaction transaction, UUID correlationId) {
        if (store.insertIfAbsent(transaction)) {
            journal(transaction, correlationId, "SUCCESS", "Core transaction was booked");
            return transaction;
        }

        CoreTransaction stored = store.findByClientTransactionRef(transaction.clientTransactionRef())
                .orElseThrow(() -> new IllegalStateException(
                        "Core transaction is missing after a conflict"));
        journal(stored, correlationId, "REPLAYED", "Stored core transaction was returned");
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
