package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Represents a request to finish an underwriting execution with a final business result.
 *
 * <p>A worker uses this completion request when an underwriting task reaches its end
 * (such as approval or rejection). It saves the final outcome, updates the loan application
 * status, and releases the active database lease.</p>
 *
 * @param guard           the guard with the execution ID, expected version, expected step, and lease owner (cannot be null)
 * @param outcomeCategory the category string describing the final result (e.g., "RULE_APPROVE", "AML_HARD_HIT")
 * @param completedAt     the time when the completion is recorded (cannot be null)
 */
public record UnderwritingExecutionCompletion(
        UnderwritingExecutionGuard guard,
        String outcomeCategory,
        Instant completedAt) {

    public UnderwritingExecutionCompletion {
        if (guard == null || completedAt == null) {
            throw new IllegalArgumentException("Completion guard and time are required");
        }
    }
}