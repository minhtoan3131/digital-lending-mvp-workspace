package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;

/**
 * Carries a recognized rejection without downstream bodies or private data.
 *
 * <p>RESOURCE_NOT_FOUND covers both a missing application and a different
 * owner. Callers must not try to distinguish those cases.</p>
 */
public final class LoanApplicationRejectedException extends RuntimeException {

    private final Reason reason;

    public LoanApplicationRejectedException(Reason reason) {
        super("The loan application operation was rejected.");
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        REQUEST_VALIDATION_FAILED,
        REQUEST_UNKNOWN_FIELD,
        IDEMPOTENCY_KEY_REQUIRED,
        IDEMPOTENCY_KEY_INVALID,
        RESOURCE_NOT_FOUND,
        IDEMPOTENCY_PAYLOAD_CONFLICT,
        APPLICATION_STATE_CONFLICT,
        DISBURSEMENT_CONFIRMATION_INVALID,
        CONCURRENT_UPDATE_CONFLICT,
        OTP_VERIFICATION_FAILED
    }
}
