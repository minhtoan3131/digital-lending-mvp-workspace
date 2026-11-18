package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A Saga acceptance that is safe for BFF code. It has only public business data and the replay
 * decision. Hashes, snapshots, persistence versions and ownership fields are left out.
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

