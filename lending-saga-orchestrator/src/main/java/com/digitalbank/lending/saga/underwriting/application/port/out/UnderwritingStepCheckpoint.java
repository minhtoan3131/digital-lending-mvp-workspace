package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Request to save a completed non-terminal step (AML, CIC or eKYC), move to the next step and
 * release the lease.
 */
public record UnderwritingStepCheckpoint(
        UnderwritingExecutionGuard guard,
        String outcomeCategory,
        Instant checkpointedAt) {

    public UnderwritingStepCheckpoint {
        if (guard == null || checkpointedAt == null) {
            throw new IllegalArgumentException("Checkpoint guard and time are required");
        }
    }
}