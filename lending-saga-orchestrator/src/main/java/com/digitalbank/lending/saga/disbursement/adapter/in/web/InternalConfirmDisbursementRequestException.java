package com.digitalbank.lending.saga.disbursement.adapter.in.web;

/**
 * A safe rejection of a request with a wrong shape. The message never holds raw input values.
 */
final class InternalConfirmDisbursementRequestException extends RuntimeException {

    private final Reason reason;

    InternalConfirmDisbursementRequestException(Reason reason, String message) {
        super(message);
        if (reason == null) {
            throw new IllegalArgumentException("reason must not be null");
        }
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }

    enum Reason {
        VALIDATION_FAILED,
        IDEMPOTENCY_KEY_INVALID
    }
}
