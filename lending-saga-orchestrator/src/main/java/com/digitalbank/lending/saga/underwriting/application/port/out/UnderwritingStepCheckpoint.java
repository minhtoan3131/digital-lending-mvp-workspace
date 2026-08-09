package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Instant;

/**
 * Represents a request to record a successful non-terminal underwriting step.
 *
 * <p>A worker uses this checkpoint to save the result of a completed step (such as AML, CIC, or eKYC),
 * advance the execution to the next step, and release the active database lease.</p>
 *
 * @param guard           the guard with the execution ID, expected version, expected step, and lease owner (cannot be null)
 * @param outcomeCategory the category string describing the step result (e.g., "AML_CLEAR")
 * @param checkpointedAt  the time when the checkpoint is recorded (cannot be null)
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