package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Values for a guarded move of an application to DISBURSEMENT_FAILED.
 *
 * <p>{@code expectedVersion} is the version the caller read before it called the fee provider.
 * The update succeeds only if the application still has this version.</p>
 */
public record FailDisbursementCommand(
        UUID loanApplicationId,
        long expectedVersion,
        Instant failedAt) {

    public FailDisbursementCommand {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (failedAt == null) {
            throw new IllegalArgumentException("failedAt must not be null");
        }
    }
}
