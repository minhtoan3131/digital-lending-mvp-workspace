package com.digitalbank.lending.saga.idempotency.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists and reads durable idempotency records.
 *
 * <p>The store only performs explicit state operations. It does not decide if a request is new,
 * duplicate, in progress or conflicting. Implementations must not hide unique-key or
 * optimistic-lock failures.</p>
 */
public interface IdempotencyRecordStore {

    /**
     * Inserts a new PROCESSING record and flushes, so a concurrent duplicate is seen at admission.
     *
     * @throws DuplicateLogicalIdempotencyRecordException when another transaction admitted the same
     * logical request
     */
    IdempotencyRecordData insertProcessing(NewIdempotencyRecord newRecord);

    IdempotencyRecordData complete(
            UUID idempotencyRecordId,
            IdempotencyCompletion completion,
            Instant completedAt
    );

    /**
     * Returns empty when the request has not been admitted.
     */
    Optional<IdempotencyRecordData> find(LogicalIdempotencyKey logicalKey);

    long count();
}

