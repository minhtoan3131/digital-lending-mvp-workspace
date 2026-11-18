package com.digitalbank.lending.saga.idempotency.api;

/**
 * Another transaction won admission of the same logical request.
 *
 * <p>Raised only for the logical-request unique constraint. Other database violations keep their
 * own meaning.</p>
 */
public final class DuplicateLogicalIdempotencyRecordException extends RuntimeException {

    public DuplicateLogicalIdempotencyRecordException(Throwable cause) {
        super("Another transaction admitted the same logical request", cause);
    }
}

