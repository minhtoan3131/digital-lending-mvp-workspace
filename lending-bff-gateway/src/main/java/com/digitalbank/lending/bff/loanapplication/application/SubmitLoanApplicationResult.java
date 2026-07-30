package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Represents a Saga acceptance that is safe for BFF application code.
 *
 * <p>The result contains only public business data and the replay decision.
 * Internal hashes, snapshots, persistence versions, and customer ownership
 * fields are deliberately excluded.</p>
 *
 * @param loanApplicationId identifier created by Saga
 * @param applicationStatus accepted initial application status
 * @param submittedAt original submission time returned by Saga
 * @param idempotencyReplayed whether Saga replayed a completed request
 */
public record SubmitLoanApplicationResult(
        UUID loanApplicationId,
        ApplicationStatus applicationStatus,
        Instant submittedAt,
        boolean idempotencyReplayed
) {

    public SubmitLoanApplicationResult {
        Objects.requireNonNull(
                loanApplicationId,
                "loanApplicationId must not be null"
        );
        Objects.requireNonNull(
                applicationStatus,
                "applicationStatus must not be null"
        );
        Objects.requireNonNull(submittedAt, "submittedAt must not be null");
    }

    /**
     * Lists statuses accepted from the submit operation.
     *
     * <p>A newly submitted application must start in
     * {@code PENDING_EVALUATION}. Other statuses are not usable here.</p>
     */
    public enum ApplicationStatus {
        PENDING_EVALUATION
    }
}

