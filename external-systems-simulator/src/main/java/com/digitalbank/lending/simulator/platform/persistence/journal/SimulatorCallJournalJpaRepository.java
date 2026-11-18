package com.digitalbank.lending.simulator.platform.persistence.journal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SimulatorCallJournalJpaRepository
        extends JpaRepository<SimulatorCallJournalEntity, UUID> {

    List<SimulatorCallJournalEntity> findAllByOrderByRecordedAtAsc();

    List<SimulatorCallJournalEntity> findByCorrelationIdOrderByRecordedAtAsc(UUID correlationId);

    List<SimulatorCallJournalEntity> findByOperationIdOrderByRecordedAtAsc(String operationId);
}