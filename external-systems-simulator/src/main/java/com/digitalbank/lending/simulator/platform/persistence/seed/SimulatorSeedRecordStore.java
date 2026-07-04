package com.digitalbank.lending.simulator.platform.persistence.seed;

import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Persistence store for Simulator seed records.
 *
 * <p>This store records that a technical seed has been applied. It hides the
 * JPA repository from the seed service, so the seed service does not need to
 * know how the seed record is stored.
 *
 * <p>The main operation is idempotent at the seed name level. If the seed
 * name already exists, the store skips the insert and returns {@code false}.
 * If the seed name does not exist, the store saves a new record and returns
 * {@code true}.
 *
 * <p>This store only works with the seed ledger table
 * {@code simulator_seed_record}. It does not store provider fixture data,
 * CRM data, Core data, DMS metadata, fault profile, call journal, loan
 * application data, or Saga state.
 */
@Component
public class SimulatorSeedRecordStore {

    private final SimulatorSeedRecordJpaRepository repository;

    /**
     * Creates the seed record store.
     *
     * @param repository the seed record repository
     */
    public SimulatorSeedRecordStore(SimulatorSeedRecordJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Records a seed if it has not been recorded before.
     *
     * <p>If a record with the same seed name already exists, this method does
     * not save a new record and returns {@code false}.
     *
     * <p>If the seed name is missing, this method saves a new seed record and
     * returns {@code true}.
     *
     * @param seedName the unique seed name
     * @param description a short seed description
     * @param appliedAt the time when the seed was applied
     * @return {@code true} when a new record is saved, or {@code false} when
     *         the seed was already recorded
     */
    public boolean recordIfMissing(String seedName, String description, Instant appliedAt) {
        if (repository.existsById(seedName)) {
            return false;
        }

        repository.saveAndFlush(SimulatorSeedRecordEntity.create(seedName, description, appliedAt));
        return true;
    }
}