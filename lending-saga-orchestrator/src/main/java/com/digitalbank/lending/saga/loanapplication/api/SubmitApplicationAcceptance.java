package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents the stable business result of an accepted submit command.
 *
 * <p>These fields are safe to store in the replay snapshot. Request-specific
 * metadata such as correlation ID and replay marker does not belong here.</p>
 *
 * @param loanApplicationId accepted loan application ID
 * @param applicationStatus initial application status
 * @param submittedAt original acceptance time
 */
public record SubmitApplicationAcceptance(
        UUID loanApplicationId,
        LoanApplicationStatus applicationStatus,
        Instant submittedAt) {

    public SubmitApplicationAcceptance {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (applicationStatus != LoanApplicationStatus.PENDING_EVALUATION) {
            throw new IllegalArgumentException("applicationStatus must be PENDING_EVALUATION");
        }
        if (submittedAt == null) {
            throw new IllegalArgumentException("submittedAt must not be null");
        }
    }
}

