package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * The stable result of an accepted submit command.
 *
 * <p>It is safe to store in the replay snapshot. Request metadata such as the correlation ID does
 * not belong here.</p>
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

