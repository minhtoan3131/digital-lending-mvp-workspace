package com.digitalbank.lending.simulator.platform.persistence.journal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for Simulator call journal records.
 *
 * <p>This repository provides database access to the
 * {@code simulator_call_journal} table.
 *
 * <p>The repository only handles persistence queries. It does not sanitize
 * journal detail, create journal records, reset journal records, or decide
 * provider behavior.
 */
interface SimulatorCallJournalJpaRepository
        extends JpaRepository<SimulatorCallJournalEntity, UUID> {

    /**
     * Finds all journal entries in the order they were recorded.
     *
     * @return all journal entities ordered by recorded time
     */
    List<SimulatorCallJournalEntity> findAllByOrderByRecordedAtAsc();

    /**
     * Finds journal entries linked to one correlation ID.
     *
     * @param correlationId the correlation ID to search by
     * @return matching journal entities ordered by recorded time
     */
    List<SimulatorCallJournalEntity> findByCorrelationIdOrderByRecordedAtAsc(UUID correlationId);

    /**
     * Finds journal entries linked to one provider operation ID.
     *
     * @param operationId the provider operation ID to search by
     * @return matching journal entities ordered by recorded time
     */
    List<SimulatorCallJournalEntity> findByOperationIdOrderByRecordedAtAsc(String operationId);
}