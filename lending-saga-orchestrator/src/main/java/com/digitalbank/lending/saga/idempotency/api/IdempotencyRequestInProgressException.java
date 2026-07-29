package com.digitalbank.lending.saga.idempotency.api;

/**
 * Indicates that the same logical command is still being processed.
 */
public final class IdempotencyRequestInProgressException extends RuntimeException {

    public IdempotencyRequestInProgressException() {
        super("The idempotent request is still being processed");
    }
}

