package com.digitalbank.lending.saga.idempotency.api;

public final class IdempotencyRequestInProgressException extends RuntimeException {

    public IdempotencyRequestInProgressException() {
        super("The idempotent request is still being processed");
    }
}

