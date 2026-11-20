package com.digitalbank.lending.saga.foundation.persistence;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain form of the probe row. It keeps the domain separate from the JPA entity.
 * It has no business meaning.
 */
public record PersistenceProbe(
        UUID id,
        String name,
        long version,
        Instant createdAt,
        Instant updatedAt
) {

    public PersistenceProbe {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("createdAt must not be null");
        }
        if (updatedAt == null) {
            throw new IllegalArgumentException("updatedAt must not be null");
        }
    }
}