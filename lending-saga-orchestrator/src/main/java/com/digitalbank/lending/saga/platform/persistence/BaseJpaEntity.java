package com.digitalbank.lending.saga.platform.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Base class for Saga JPA entities.
 *
 * <p>This class provides common persistence fields for database-backed
 * records: ID, optimistic locking version, created time, and updated time.
 *
 * <p>It is part of the persistence model. Domain objects must not extend
 * this class and must not depend on JPA annotations.
 *
 * <p>The {@code version} field is managed by JPA optimistic locking.
 * The timestamps are set by application code using the shared Saga clock.
 */
@MappedSuperclass
public abstract class BaseJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BaseJpaEntity() {
        // Required by JPA.
    }

    /**
     * Creates a new JPA entity with a generated ID and initial timestamps.
     *
     * <p>The version is not set here because it is managed by JPA.
     *
     * @param id the entity ID
     * @param now the current time from the shared Saga clock
     */
    protected BaseJpaEntity(UUID id, Instant now) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (now == null) {
            throw new IllegalArgumentException("now must not be null");
        }

        this.id = id;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Returns the entity ID.
     *
     * @return the entity ID
     */
    public UUID id() {
        return id;
    }

    /**
     * Returns the optimistic locking version.
     *
     * <p>For a new entity that is not persisted yet, this method returns
     * {@code 0}.
     *
     * @return the entity version
     */
    public long version() {
        return version == null ? 0L : version;
    }

    /**
     * Returns the creation time.
     *
     * @return the creation time
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * Returns the last update time.
     *
     * @return the last update time
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * Updates the last update time.
     *
     * <p>Application code should pass time from the shared Saga clock.
     *
     * @param now the current time
     */
    protected void touch(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("now must not be null");
        }

        this.updatedAt = now;
    }
}