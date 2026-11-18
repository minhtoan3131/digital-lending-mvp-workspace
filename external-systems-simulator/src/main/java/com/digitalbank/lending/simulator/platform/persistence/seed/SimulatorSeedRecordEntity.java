package com.digitalbank.lending.simulator.platform.persistence.seed;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * JPA entity of {@code simulator_seed_record}, a ledger of applied technical seeds. The seed
 * name is the primary key, so one seed never creates duplicates.
 */
@Entity
@Table(name = "simulator_seed_record")
class SimulatorSeedRecordEntity {

    @Id
    @Column(name = "seed_name", nullable = false, length = 64)
    private String seedName;

    @Column(name = "description", nullable = false, length = 256)
    private String description;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    protected SimulatorSeedRecordEntity() {
        // Required by JPA.
    }

    private SimulatorSeedRecordEntity(String seedName, String description, Instant appliedAt) {
        if (seedName == null || seedName.isBlank()) {
            throw new IllegalArgumentException("seedName must not be blank");
        }
        if (seedName.length() > 64) {
            throw new IllegalArgumentException("seedName must not be longer than 64 characters");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("description must not be blank");
        }
        if (description.length() > 256) {
            throw new IllegalArgumentException("description must not be longer than 256 characters");
        }
        if (appliedAt == null) {
            throw new IllegalArgumentException("appliedAt must not be null");
        }

        this.seedName = seedName;
        this.description = description;
        this.appliedAt = appliedAt;
    }

    static SimulatorSeedRecordEntity create(String seedName, String description, Instant appliedAt) {
        return new SimulatorSeedRecordEntity(seedName, description, appliedAt);
    }
}