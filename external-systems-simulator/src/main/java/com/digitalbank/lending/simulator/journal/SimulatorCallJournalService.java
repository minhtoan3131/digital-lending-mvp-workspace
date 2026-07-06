package com.digitalbank.lending.simulator.journal;

import com.digitalbank.lending.simulator.platform.persistence.journal.SimulatorCallJournalStore;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for reading and resetting the Simulator call journal.
 *
 * <p>This service is the application entry point for journal query and reset
 * operations used by admin commands and tests.
 *
 * <p>The service can list journal entries in three ways:
 *
 * <ul>
 *     <li>list all entries</li>
 *     <li>list entries by correlation ID</li>
 *     <li>list entries by provider operation ID</li>
 * </ul>
 *
 * <p>The service can also reset the journal by deleting all journal entries.
 *
 * <p>This service only manages journal records. It does not reset provider
 * state, seed data, fault profile state, Saga state, Outbox records, or DLQ
 * records.
 */
@Service
public class SimulatorCallJournalService {

    private final SimulatorCallJournalStore store;

    /**
     * Creates the call journal service.
     *
     * @param store the persistence store for call journal records
     */
    public SimulatorCallJournalService(SimulatorCallJournalStore store) {
        this.store = store;
    }

    /**
     * Lists all journal entries ordered by recorded time.
     *
     * @return all journal entries
     */
    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listAll() {
        return store.listAll();
    }

    /**
     * Lists journal entries for one correlation ID.
     *
     * @param correlationId the correlation ID to search by
     * @return matching journal entries ordered by recorded time
     */
    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listByCorrelationId(UUID correlationId) {
        return store.listByCorrelationId(correlationId);
    }

    /**
     * Lists journal entries for one provider operation ID.
     *
     * @param operationId the provider operation ID to search by
     * @return matching journal entries ordered by recorded time
     */
    @Transactional(readOnly = true)
    public List<SimulatorCallJournalEntry> listByOperationId(String operationId) {
        return store.listByOperationId(operationId);
    }

    /**
     * Deletes all journal entries.
     *
     * <p>This resets only the call journal. It does not reset any provider
     * state or other Simulator state.
     *
     * @return the reset result with the number of deleted records
     */
    @Transactional
    public SimulatorCallJournalResetResult reset() {
        return new SimulatorCallJournalResetResult(store.reset());
    }
}