package com.digitalbank.lending.saga.idempotency.api;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists and reads durable idempotency records.
 *
 * <p>The store does not decide whether a request is new, duplicate, in
 * progress, or conflicting. W2 owns that decision. This port only performs
 * explicit durable state operations.</p>
 *
 * <p>Implementations must not hide unique-key or optimistic-lock failures.
 * The W2 use case needs those failures to resolve concurrent requests safely.</p>
 */
public interface IdempotencyRecordStore {

    /**
     * Inserts a new PROCESSING record and flushes the unique constraint.
     *
     * <p>Flushing inside this operation makes a concurrent duplicate visible
     * at the admission boundary instead of delaying it until transaction
     * commit.</p>
     *
     * @param newRecord validated admission data
     * @return persisted PROCESSING record
     * @throws DuplicateLogicalIdempotencyRecordException when another
     *         transaction admitted the same logical request
     */
    IdempotencyRecordData insertProcessing(NewIdempotencyRecord newRecord);

    /**
     * Transitions one PROCESSING record to COMPLETED.
     *
     * @param idempotencyRecordId durable record ID
     * @param completion stable resource and replay result
     * @param completedAt completion time
     * @return completed durable record
     */
    IdempotencyRecordData complete(
            UUID idempotencyRecordId,
            IdempotencyCompletion completion,
            Instant completedAt
    );

    /**
     * Finds a durable record by logical request identity.
     *
     * @param logicalKey logical request identity
     * @return record, or empty when the request has not been admitted
     */
    Optional<IdempotencyRecordData> find(LogicalIdempotencyKey logicalKey);

    /**
     * Counts durable idempotency records.
     *
     * @return row count
     */
    long count();
}

