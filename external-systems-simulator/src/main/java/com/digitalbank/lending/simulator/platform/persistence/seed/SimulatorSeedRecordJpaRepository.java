package com.digitalbank.lending.simulator.platform.persistence.seed;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for Simulator seed records.
 *
 * <p>This repository works with the {@code simulator_seed_record} table.
 * The table records which technical seed has already been applied.
 *
 * <p>The entity ID is the seed name. This allows the seed flow to check
 * whether a seed was already applied before creating a new record.
 *
 * <p>This repository does not store provider fixture data. It is not used
 * for CRM data, Core data, DMS metadata, fault profile, call journal, loan
 * application data, or Saga state.
 */
interface SimulatorSeedRecordJpaRepository
        extends JpaRepository<SimulatorSeedRecordEntity, String> {
}