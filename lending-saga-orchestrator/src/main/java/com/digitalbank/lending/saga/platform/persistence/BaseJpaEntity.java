package com.digitalbank.lending.saga.platform.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Base class for Saga JPA entities: ID, version, created time and updated time.
 *
 * <p>It is part of the persistence model. Domain objects must not extend it. JPA manages the
 * version. Application code sets the timestamps from the shared Saga clock.</p>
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

    public UUID id() {
        return id;
    }

    public long version() {
        return version == null ? 0L : version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    protected void touch(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("now must not be null");
        }

        this.updatedAt = now;
    }
}