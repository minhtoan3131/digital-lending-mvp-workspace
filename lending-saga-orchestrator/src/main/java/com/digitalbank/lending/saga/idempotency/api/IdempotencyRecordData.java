package com.digitalbank.lending.saga.idempotency.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a durable idempotency record outside the JPA persistence model.
 *
 * <p>State-dependent fields follow a strict contract. PROCESSING has no stable
 * result. COMPLETED has both a resource reference and a replay snapshot.
 * FAILED has a replay snapshot and may have a resource only when both resource
 * fields are present.</p>
 *
 * <p>The constructor repeats the database state constraint so invalid records
 * fail close when data is created or mapped from persistence.</p>
 */
public record IdempotencyRecordData(
        UUID idempotencyRecordId,
        LogicalIdempotencyKey logicalKey,
        String requestHash,
        int fingerprintVersion,
        IdempotencyProcessingStatus processingStatus,
        IdempotencyResourceType resourceType,
        UUID resourceId,
        String responseSnapshot,
        Integer snapshotSchemaVersion,
        Instant expiresAt,
        long version,
        Instant createdAt,
        Instant updatedAt
) {

    public IdempotencyRecordData {
        if (idempotencyRecordId == null) {
            throw new IllegalArgumentException("idempotencyRecordId must not be null");
        }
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
        if (processingStatus == null) {
            throw new IllegalArgumentException("processingStatus must not be null");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (createdAt == null || updatedAt == null || updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("record timestamps are invalid");
        }
        if (expiresAt != null && !expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("expiresAt must be after createdAt");
        }

        validateState(
                processingStatus,
                resourceType,
                resourceId,
                responseSnapshot,
                snapshotSchemaVersion
        );
    }

    private static void validateState(
            IdempotencyProcessingStatus status,
            IdempotencyResourceType resourceType,
            UUID resourceId,
            String responseSnapshot,
            Integer snapshotSchemaVersion
    ) {
        if (status == IdempotencyProcessingStatus.PROCESSING) {
            if (resourceType != null || resourceId != null
                    || responseSnapshot != null || snapshotSchemaVersion != null) {
                throw new IllegalArgumentException(
                        "PROCESSING record must not have a stable result"
                );
            }
            return;
        }

        if (responseSnapshot == null || responseSnapshot.isBlank()
                || snapshotSchemaVersion == null || snapshotSchemaVersion <= 0) {
            throw new IllegalArgumentException(
                    "Terminal record must have a replay snapshot"
            );
        }

        if (status == IdempotencyProcessingStatus.COMPLETED
                && (resourceType == null || resourceId == null)) {
            throw new IllegalArgumentException(
                    "COMPLETED record must reference a resource"
            );
        }

        if ((resourceType == null) != (resourceId == null)) {
            throw new IllegalArgumentException(
                    "resourceType and resourceId must both be present or absent"
            );
        }
    }
}

