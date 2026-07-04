package com.digitalbank.lending.simulator.platform.persistence.probe;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity for the Simulator persistence probe table.
 *
 * <p>This entity maps to {@code simulator_persistence_probe}. The table is
 * used only to prove that Simulator can use PostgreSQL, Flyway, JPA, and
 * transaction boundaries.
 *
 * <p>This entity is not a provider fixture, fault profile, call journal,
 * DMS metadata record, Fee transaction, Core transaction, or Saga business
 * state.
 *
 * <p>The entity keeps basic validation close to the persistence probe data
 * so invalid probe records are rejected before they are saved.
 */
@Entity
@Table(name = "simulator_persistence_probe")
class SimulatorPersistenceProbeEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SimulatorPersistenceProbeEntity() {
        // Required by JPA.
    }

    private SimulatorPersistenceProbeEntity(UUID id, String name, Instant createdAt) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("createdAt must not be null");
        }

        this.id = id;
        setName(name);
        this.createdAt = createdAt;
    }

    static SimulatorPersistenceProbeEntity create(UUID id, String name, Instant createdAt) {
        return new SimulatorPersistenceProbeEntity(id, name, createdAt);
    }

    SimulatorPersistenceProbe toResult() {
        return new SimulatorPersistenceProbe(id, name, createdAt);
    }

    private void setName(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (value.length() > 64) {
            throw new IllegalArgumentException("name must not be longer than 64 characters");
        }

        this.name = value;
    }
}
