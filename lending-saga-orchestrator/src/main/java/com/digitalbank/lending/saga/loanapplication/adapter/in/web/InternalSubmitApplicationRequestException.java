package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

/**
 * A safe rejection of an internal submit request. The reason is mapped to an error code. It must
 * not
 * hold raw header values or body data.
 */
public final class InternalSubmitApplicationRequestException extends RuntimeException {

    private final Reason reason;

    public InternalSubmitApplicationRequestException(Reason reason, String message) {
        super(message);
        if (reason == null) {
            throw new IllegalArgumentException("reason must not be null");
        }
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        VALIDATION_FAILED,
        IDEMPOTENCY_KEY_INVALID
    }
}

