package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;

/**
 * Signals a known Saga rejection that the BFF can map safely.
 *
 * <p>The exception carries a stable reason instead of a raw downstream
 * message. Only the in-progress reason may contain a validated retry delay.</p>
 */
public final class SubmissionRejectedException extends RuntimeException {

    private final Reason reason;
    private final Integer retryAfterSeconds;

    public SubmissionRejectedException(Reason reason) {
        this(reason, null);
    }

    public SubmissionRejectedException(Reason reason, Integer retryAfterSeconds) {
        super("Loan application submission was rejected");
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
        this.retryAfterSeconds = retryAfterSeconds;

        if (reason == Reason.IDEMPOTENCY_REQUEST_IN_PROGRESS
                && (retryAfterSeconds == null || retryAfterSeconds <= 0)) {
            throw new IllegalArgumentException(
                    "retryAfterSeconds must be positive for an in-progress request"
            );
        }
        if (reason != Reason.IDEMPOTENCY_REQUEST_IN_PROGRESS
                && retryAfterSeconds != null) {
            throw new IllegalArgumentException(
                    "retryAfterSeconds is allowed only for an in-progress request"
            );
        }
    }

    public Reason reason() {
        return reason;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    /**
     * Lists downstream rejection meanings understood by the BFF.
     */
    public enum Reason {
        REQUEST_VALIDATION_FAILED,
        REQUEST_UNKNOWN_FIELD,
        IDEMPOTENCY_KEY_REQUIRED,
        IDEMPOTENCY_KEY_INVALID,
        IDEMPOTENCY_REQUEST_IN_PROGRESS,
        IDEMPOTENCY_PAYLOAD_CONFLICT
    }
}

