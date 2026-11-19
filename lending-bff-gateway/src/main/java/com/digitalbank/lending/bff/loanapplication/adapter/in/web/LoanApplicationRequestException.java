package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

/** Signals invalid public request data without retaining the submitted value. */
final class LoanApplicationRequestException extends RuntimeException {

    private final Reason reason;

    LoanApplicationRequestException() {
        this(Reason.VALIDATION_FAILED);
    }

    LoanApplicationRequestException(Reason reason) {
        super("The request is invalid.");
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
