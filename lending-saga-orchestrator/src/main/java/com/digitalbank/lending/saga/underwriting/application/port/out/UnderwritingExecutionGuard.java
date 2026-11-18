package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import java.util.UUID;

/**
 * Values that make a step change safe: the execution ID, version, step and lease owner. They
 * make sure no other worker changed or reclaimed the task.
 */
public record UnderwritingExecutionGuard(
        UUID underwritingExecutionId,
        long expectedVersion,
        UnderwritingStep expectedStep,
        String leaseOwner) {

    public UnderwritingExecutionGuard {
        if (underwritingExecutionId == null) {
            throw new IllegalArgumentException("underwritingExecutionId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (expectedStep == null || expectedStep == UnderwritingStep.COMPLETED) {
            throw new IllegalArgumentException("expectedStep must be an active provider step");
        }
        if (leaseOwner == null || leaseOwner.isBlank()) {
            throw new IllegalArgumentException("leaseOwner must not be blank");
        }
    }
}