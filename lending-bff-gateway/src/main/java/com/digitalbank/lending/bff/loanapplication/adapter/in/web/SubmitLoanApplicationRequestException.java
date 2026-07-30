package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

/**
 * Signals a public submit request that cannot become an application command.
 */
final class SubmitLoanApplicationRequestException extends RuntimeException {

    private final Reason reason;

    private SubmitLoanApplicationRequestException(Reason reason) {
        super("Loan application request is invalid");
        this.reason = reason;
    }

    static SubmitLoanApplicationRequestException invalidRequest() {
        return new SubmitLoanApplicationRequestException(Reason.VALIDATION_FAILED);
    }

    static SubmitLoanApplicationRequestException invalidIdempotencyKey() {
        return new SubmitLoanApplicationRequestException(Reason.IDEMPOTENCY_KEY_INVALID);
    }

    Reason reason() {
        return reason;
    }

    enum Reason {
        VALIDATION_FAILED,
        IDEMPOTENCY_KEY_INVALID
    }
}

