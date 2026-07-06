package com.digitalbank.lending.simulator.platform.persistence.journal;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalSanitizer;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Persistence store for Simulator call journal entries.
 *
 * <p>This store is the persistence boundary for the call journal capability.
 * It hides JPA entity and repository details from the journal services.
 *
 * <p>The store supports four basic journal operations:
 *
 * <ul>
 *     <li>append a new journal entry</li>
 *     <li>list all journal entries</li>
 *     <li>list journal entries by correlation ID</li>
 *     <li>list journal entries by operation ID</li>
 *     <li>reset the journal</li>
 * </ul>
 *
 * <p>The store sanitizes the detail field before creating the JPA entity. This
 * prevents common token or secret values from being persisted in the journal.
 *
 * <p>This store only manages journal records. It does not reset provider state,
 * seed data, fault profile state, Saga state, Outbox records, or DLQ records.
 */
@Component
public class SimulatorCallJournalStore {

    private final SimulatorCallJournalJpaRepository repository;

    /**
     * Creates the call journal store.
     *
     * @param repository the JPA repository for call journal persistence
     */
    public SimulatorCallJournalStore(SimulatorCallJournalJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Appends one journal entry.
     *
     * <p>The command detail is sanitized before it is persisted.
     *
     * @param id the generated journal entry ID
     * @param command the journal write command
     * @param recordedAt the time when the journal entry was recorded
     * @return the persisted journal entry
     */
    public SimulatorCallJournalEntry append(
            UUID id,
            SimulatorCallJournalWriteCommand command,
            Instant recordedAt
    ) {
        String sanitizedDetail = SimulatorCallJournalSanitizer.sanitize(command.detail());

        SimulatorCallJournalEntity entity = SimulatorCallJournalEntity.create(
                id,
                command,
                sanitizedDetail,
                recordedAt
        );

        return repository.saveAndFlush(entity).toEntry();
    }

    /**
     * Lists all journal entries ordered by recorded time.
     *
     * @return all journal entries
     */
    public List<SimulatorCallJournalEntry> listAll() {
        return repository.findAllByOrderByRecordedAtAsc()
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    /**
     * Lists journal entries for one correlation ID.
     *
     * @param correlationId the correlation ID to search by
     * @return matching journal entries ordered by recorded time
     */
    public List<SimulatorCallJournalEntry> listByCorrelationId(UUID correlationId) {
        return repository.findByCorrelationIdOrderByRecordedAtAsc(correlationId)
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    /**
     * Lists journal entries for one provider operation ID.
     *
     * @param operationId the provider operation ID to search by
     * @return matching journal entries ordered by recorded time
     */
    public List<SimulatorCallJournalEntry> listByOperationId(String operationId) {
        return repository.findByOperationIdOrderByRecordedAtAsc(operationId)
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    /**
     * Deletes all journal entries.
     *
     * <p>This method resets only the call journal table. It does not reset any
     * provider state or other Simulator state.
     *
     * @return the number of journal records deleted
     */
    public long reset() {
        long deletedRecords = repository.count();
        repository.deleteAllInBatch();
        return deletedRecords;
    }
}