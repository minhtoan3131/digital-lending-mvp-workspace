package com.digitalbank.lending.saga.idempotency.api;

/**
 * Indicates that another transaction won logical request admission.
 *
 * <p>This exception is raised only for the named logical-request unique
 * constraint. Other database violations must keep their original meaning.</p>
 */
public final class DuplicateLogicalIdempotencyRecordException extends RuntimeException {

    public DuplicateLogicalIdempotencyRecordException(Throwable cause) {
        super("Another transaction admitted the same logical request", cause);
    }
}

