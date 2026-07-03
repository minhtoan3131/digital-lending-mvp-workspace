package com.digitalbank.lending.saga.platform.persistence.probe;

import com.digitalbank.lending.saga.foundation.persistence.PersistenceProbe;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity for the technical persistence probe table.
 *
 * <p>This entity is used only by the Saga persistence foundation.
 * It proves that Flyway, JPA mapping, transactions, optimistic locking,
 * Clock, and IdGenerator work with PostgreSQL.
 *
 * <p>This class is a persistence model and contains JPA annotations.
 * It maps to {@code persistence_probe} and can be converted to the
 * domain object {@link PersistenceProbe}.
 *
 * <p>It must not be used as a business entity for loan applications,
 * disbursements, idempotency, outbox, DLQ, or audit records.
 */
@Entity
@Table(name = "persistence_probe")
class PersistenceProbeEntity extends BaseJpaEntity {

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    protected PersistenceProbeEntity() {
        // Required by JPA.
    }

    private PersistenceProbeEntity(UUID id, String name, Instant now) {
        super(id, now);
        setName(name);
    }

    /**
     * Creates a new persistence probe entity.
     *
     * <p>The ID and timestamp are passed in by application code so tests can
     * use fixed values.
     *
     * @param id the entity ID
     * @param name the probe name
     * @param now the current time from the shared Saga clock
     * @return a new persistence probe entity
     */
    static PersistenceProbeEntity create(UUID id, String name, Instant now) {
        return new PersistenceProbeEntity(id, name, now);
    }

    /**
     * Changes the probe name and updates the last update time.
     *
     * @param newName the new probe name
     * @param now the current time from the shared Saga clock
     */
    void rename(String newName, Instant now) {
        setName(newName);
        touch(now);
    }

    /**
     * Converts this JPA entity to the domain object.
     *
     * <p>The domain object has no JPA annotations and is safe to use outside
     * the persistence model.
     *
     * @return the domain persistence probe
     */
    PersistenceProbe toDomain() {
        return new PersistenceProbe(
                id(),
                name,
                version(),
                createdAt(),
                updatedAt()
        );
    }

    /**
     * Sets the probe name after basic validation.
     *
     * @param value the probe name
     */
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