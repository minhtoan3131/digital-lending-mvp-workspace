package com.digitalbank.lending.saga.idempotency.api;

/**
 * Indicates that an idempotency key was reused with a different payload.
 */
public final class IdempotencyPayloadConflictException extends RuntimeException {

    public IdempotencyPayloadConflictException() {
        super("The idempotency key was already used with a different payload");
    }
}

