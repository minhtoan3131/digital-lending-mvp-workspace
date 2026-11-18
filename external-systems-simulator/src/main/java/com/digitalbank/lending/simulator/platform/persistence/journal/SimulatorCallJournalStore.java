package com.digitalbank.lending.simulator.platform.persistence.journal;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalSanitizer;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Persistence boundary of the call journal: append, list (all, by correlation ID, by
 * operation ID) and reset. It sanitizes the detail before creating the entity.
 */
@Component
public class SimulatorCallJournalStore {

    private final SimulatorCallJournalJpaRepository repository;

    public SimulatorCallJournalStore(SimulatorCallJournalJpaRepository repository) {
        this.repository = repository;
    }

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

    public List<SimulatorCallJournalEntry> listAll() {
        return repository.findAllByOrderByRecordedAtAsc()
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    public List<SimulatorCallJournalEntry> listByCorrelationId(UUID correlationId) {
        return repository.findByCorrelationIdOrderByRecordedAtAsc(correlationId)
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    public List<SimulatorCallJournalEntry> listByOperationId(String operationId) {
        return repository.findByOperationIdOrderByRecordedAtAsc(operationId)
                .stream()
                .map(SimulatorCallJournalEntity::toEntry)
                .toList();
    }

    public long reset() {
        long deletedRecords = repository.count();
        repository.deleteAllInBatch();
        return deletedRecords;
    }
}