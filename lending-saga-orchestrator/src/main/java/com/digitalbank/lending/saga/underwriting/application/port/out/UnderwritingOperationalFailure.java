package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Represents a request to record an internal operational failure during underwriting.
 *
 * <p>A worker uses this request when a technical issue occurs (such as a token error,
 * configuration error, or database connection failure). It saves a sanitized error code,
 * stops automatic retries, and keeps the loan application in PENDING_EVALUATION so that
 * technical operators can investigate without rejecting the customer by mistake.</p>
 *
 * @param guard           the guard with the execution ID, expected version, expected step, and lease owner (cannot be null)
 * @param outcomeCategory the category string describing the operational issue (e.g., "OPERATIONAL_FAILURE")
 * @param errorCode       the sanitized internal error code (cannot be null, e.g., "SERVICE_TOKEN_REJECTED")
 * @param failedAt        the time when the operational failure is recorded (cannot be null)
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