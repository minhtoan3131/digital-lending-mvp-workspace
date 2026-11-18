package com.digitalbank.lending.saga.idempotency.api;

import java.util.UUID;

/**
 * Identifies one logical idempotent client command.
 *
 * <p>The principal comes from trusted authentication, not from the request body. The request hash
 * is not part of the key. It is used to detect a reused key with a different payload.</p>
 */
public record LogicalIdempotencyKey(
        String principalId,
        IdempotencyOperationType operationType,
        UUID idempotencyKey
) {

    public LogicalIdempotencyKey {
        if (principalId == null || principalId.isBlank()) {
            throw new IllegalArgumentException("principalId must not be blank");
        }
        if (!principalId.equals(principalId.strip()) || principalId.length() > 128) {
            throw new IllegalArgumentException("principalId has an invalid length");
        }
        if (operationType == null) {
            throw new IllegalArgumentException("operationType must not be null");
        }
        if (idempotencyKey == null || idempotencyKey.version() != 4) {
            throw new IllegalArgumentException("idempotencyKey must be a UUID v4");
        }
    }
}
