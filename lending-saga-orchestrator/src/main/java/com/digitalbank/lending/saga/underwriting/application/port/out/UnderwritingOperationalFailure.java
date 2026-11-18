package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Request to record an internal technical failure, such as a token, configuration or database
 * error. It saves a sanitized error code, stops automatic retries, and keeps the loan application
 * in PENDING_EVALUATION so operators can investigate and the customer is not rejected by mistake.
 */
public record UnderwritingOperationalFailure(
        UnderwritingExecutionGuard guard,
        String outcomeCategory,
        String errorCode,
        Instant failedAt) {

    public UnderwritingOperationalFailure {
        if (guard == null || failedAt == null) {
            throw new IllegalArgumentException("Failure guard and time are required");
        }
    }
}