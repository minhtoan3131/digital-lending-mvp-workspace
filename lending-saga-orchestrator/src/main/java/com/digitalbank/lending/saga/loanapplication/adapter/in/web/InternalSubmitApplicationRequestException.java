package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

/**
 * Describes a safe internal submit request rejection.
 *
 * <p>The reason is used for error-code mapping. Raw header values and request
 * body data must not be stored in this exception.</p>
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

