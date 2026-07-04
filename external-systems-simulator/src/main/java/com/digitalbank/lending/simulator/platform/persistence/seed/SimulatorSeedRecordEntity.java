package com.digitalbank.lending.simulator.platform.persistence.seed;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * JPA entity for a Simulator seed record.
 *
 * <p>This entity maps to {@code simulator_seed_record}. The table works as a
 * small seed ledger. It records which technical seed has already been applied.
 *
 * <p>The primary key is {@code seedName}. Because of that, the same seed can
 * be run many times without creating duplicate records.
 *
 * <p>This entity does not store provider fixture data. It is not CRM data,
 * Core data, DMS metadata, fault profile, call journal, loan application data,
 * or Saga state.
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

    /**
     * Creates an empty entity for JPA.
     */
    protected SimulatorSeedRecordEntity() {
        // Required by JPA.
    }

    /**
     * Creates a seed record entity.
     *
     * @param seedName the unique seed name
     * @param description a short seed description
     * @param appliedAt the time when the seed was applied
     */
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

    /**
     * Creates a new seed record entity.
     *
     * @param seedName the unique seed name
     * @param description a short seed description
     * @param appliedAt the time when the seed was applied
     * @return the created seed record entity
     */
    static SimulatorSeedRecordEntity create(String seedName, String description, Instant appliedAt) {
        return new SimulatorSeedRecordEntity(seedName, description, appliedAt);
    }
}