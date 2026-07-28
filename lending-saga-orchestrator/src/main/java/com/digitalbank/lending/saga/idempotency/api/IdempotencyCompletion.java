package com.digitalbank.lending.saga.idempotency.api;

import java.util.UUID;

/**
 * Carries the stable result used to complete an idempotency record.
 *
 * <p>The snapshot contains only the client-safe response needed for replay.
 * It must not contain authentication data, provider secrets, or the full
 * incoming request.</p>
 *
 * @param resourceType type of accepted durable resource
 * @param resourceId accepted resource ID
 * @param responseSnapshot client-safe JSON object used for replay
 * @param snapshotSchemaVersion snapshot contract version
 */
public record IdempotencyCompletion(
        IdempotencyResourceType resourceType,
        UUID resourceId,
        String responseSnapshot,
        int snapshotSchemaVersion
) {

    public IdempotencyCompletion {
        if (resourceType == null) {
            throw new IllegalArgumentException("resourceType must not be null");
        }
        if (resourceId == null) {
            throw new IllegalArgumentException("resourceId must not be null");
        }
        if (responseSnapshot == null || responseSnapshot.isBlank()) {
            throw new IllegalArgumentException("responseSnapshot must not be blank");
        }
        if (snapshotSchemaVersion <= 0) {
            throw new IllegalArgumentException(
                    "snapshotSchemaVersion must be positive"
            );
        }
    }
}

