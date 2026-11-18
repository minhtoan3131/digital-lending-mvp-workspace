package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Request to finish an execution with a final business result and release the lease.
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