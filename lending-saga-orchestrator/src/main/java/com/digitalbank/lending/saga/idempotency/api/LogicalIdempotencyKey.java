package com.digitalbank.lending.saga.idempotency.api;

import java.util.UUID;

/**
 * Identifies one logical idempotent client command.
 *
 * <p>The principal comes from trusted authentication context, not from a
 * request body. The request hash is intentionally not part of this key:
 * W2 uses the hash to detect a reused key with a different payload.</p>
 *
 * @param principalId trusted authenticated principal
 * @param operationType command type
 * @param idempotencyKey client-provided UUID v4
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
