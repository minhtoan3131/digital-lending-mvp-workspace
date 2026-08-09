package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import java.util.UUID;

/**
 * Holds verification details required to safely update an underwriting execution in the database.
 *
 * <p>A worker uses this guard during step transitions (such as checkpoint, completion,
 * or operational failure) to ensure that no other worker has changed or reclaimed the task.</p>
 *
 * @param underwritingExecutionId the unique ID of the underwriting execution record (cannot be null)
 * @param expectedVersion          the expected database version for optimistic locking (must not be negative)
 * @param expectedStep             the active provider step expected before transition (cannot be null or COMPLETED)
 * @param leaseOwner               the ID of the worker currently holding the active lease (cannot be blank)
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