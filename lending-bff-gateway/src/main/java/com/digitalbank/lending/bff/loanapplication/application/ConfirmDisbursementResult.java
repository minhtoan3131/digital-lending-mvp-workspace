package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The checked answer of Saga. {@code acceptedAt} is the time Saga saved the confirmation. A replay
 * returns the same values as the first answer.
 */
public record ConfirmDisbursementResult(
        UUID loanApplicationId,
        UUID disbursementTransactionId,
        GetLoanApplicationResult.ApplicationStatus applicationStatus,
        Instant acceptedAt,
        boolean idempotencyReplayed) {

    public ConfirmDisbursementResult {
        Objects.requireNonNull(loanApplicationId, "loanApplicationId must not be null");
        Objects.requireNonNull(
                disbursementTransactionId, "disbursementTransactionId must not be null");
        Objects.requireNonNull(applicationStatus, "applicationStatus must not be null");
        Objects.requireNonNull(acceptedAt, "acceptedAt must not be null");
    }
}
