package com.digitalbank.lending.saga.foundation.persistence;

import java.time.Instant;
import java.util.UUID;

/**
 * Technical probe used only by persistence foundation tests.
 *
 * <p>It shows that a domain object can stay separate from its JPA entity. It is not a business
 * model.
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