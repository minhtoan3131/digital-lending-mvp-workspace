package com.digitalbank.lending.saga.idempotency.api;

import java.time.Instant;

/**
 * Carries data required to admit a new logical request as PROCESSING.
 *
 * <p>A new record has no resource or response snapshot yet. Those fields are
 * added only after the business operation completes successfully.</p>
 *
 * @param logicalKey trusted logical request identity
 * @param requestHash lowercase SHA-256 of the canonical request
 * @param fingerprintVersion canonical fingerprint version
 * @param createdAt admission time
 * @param expiresAt optional retention marker
 */
public record NewIdempotencyRecord(
        LogicalIdempotencyKey logicalKey,
        String requestHash,
        int fingerprintVersion,
        Instant createdAt,
        Instant expiresAt
) {

    public NewIdempotencyRecord {
        if (logicalKey == null) {
            throw new IllegalArgumentException("logicalKey must not be null");
        }
        if (requestHash == null || !requestHash.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException(
                    "requestHash must be a lowercase SHA-256 value"
            );
        }
        if (fingerprintVersion <= 0) {
            throw new IllegalArgumentException("fingerprintVersion must be positive");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("createdAt must not be null");
        }
        if (expiresAt != null && !expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("expiresAt must be after createdAt");
        }
    }
}

