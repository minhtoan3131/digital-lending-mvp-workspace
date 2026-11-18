package com.digitalbank.lending.saga.idempotency.api;

public final class IdempotencyPayloadConflictException extends RuntimeException {

    public IdempotencyPayloadConflictException() {
        super("The idempotency key was already used with a different payload");
    }
}

