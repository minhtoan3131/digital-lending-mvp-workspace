package com.digitalbank.lending.saga.foundation.persistence;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a technical persistence probe in the Saga domain layer.
 *
 * <p>This object is used only by persistence foundation tests.
 * It proves that Saga can keep a domain object separate from the JPA
 * entity used to store the same data.
 *
 * <p>This object has no JPA annotations and must not be used as a business
 * model for loan applications, disbursements, idempotency, outbox, DLQ,
 * or audit records.
 *
 * @param id the probe ID
 * @param name the probe name
 * @param version the optimistic locking version
 * @param createdAt the time when the probe was created
 * @param updatedAt the time when the probe was last updated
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