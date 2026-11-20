package com.digitalbank.lending.saga.platform.persistence.probe;

import com.digitalbank.lending.saga.foundation.persistence.PersistenceProbe;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity of {@code persistence_probe}. It only proves that Flyway, JPA, transactions and
 * optimistic locking work with PostgreSQL. It has no business meaning.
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

    static PersistenceProbeEntity create(UUID id, String name, Instant now) {
        return new PersistenceProbeEntity(id, name, now);
    }

    void rename(String newName, Instant now) {
        setName(newName);
        touch(now);
    }

    PersistenceProbe toDomain() {
        return new PersistenceProbe(
                id(),
                name,
                version(),
                createdAt(),
                updatedAt()
        );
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