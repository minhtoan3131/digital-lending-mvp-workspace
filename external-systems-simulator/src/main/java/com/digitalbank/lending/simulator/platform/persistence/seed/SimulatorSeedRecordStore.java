package com.digitalbank.lending.simulator.platform.persistence.seed;

import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Records applied seeds. It is idempotent by seed name: it returns {@code false} when the
 * seed already exists and {@code true} when it saves a new one.
 */
@Component
public class SimulatorSeedRecordStore {

    private final SimulatorSeedRecordJpaRepository repository;

    public SimulatorSeedRecordStore(SimulatorSeedRecordJpaRepository repository) {
        this.repository = repository;
    }

    public boolean recordIfMissing(String seedName, String description, Instant appliedAt) {
        if (repository.existsById(seedName)) {
            return false;
        }

        repository.saveAndFlush(SimulatorSeedRecordEntity.create(seedName, description, appliedAt));
        return true;
    }
}