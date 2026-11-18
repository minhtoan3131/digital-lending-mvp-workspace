package com.digitalbank.lending.simulator.journal;

import com.digitalbank.lending.simulator.platform.persistence.journal.SimulatorCallJournalStore;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and resets the call journal for admin commands and tests. It does not reset
 * provider, seed, fault profile, Saga, Outbox or DLQ state.
 */
@Service
public class SimulatorCallJournalService {

    private final SimulatorCallJournalStore store;

    public SimulatorCallJournalService(SimulatorCallJournalStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listAll() {
        return store.listAll();
    }

    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listByCorrelationId(UUID correlationId) {
        return store.listByCorrelationId(correlationId);
    }

    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listByOperationId(String operationId) {
        return store.listByOperationId(operationId);
    }

    @Transactional
    public SimulatorCallJournalResetResult reset() {
        return new SimulatorCallJournalResetResult(store.reset());
    }
}