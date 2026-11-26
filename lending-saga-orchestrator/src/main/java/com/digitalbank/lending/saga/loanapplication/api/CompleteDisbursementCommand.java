package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Values for a guarded move of an application to DISBURSED.
 *
 * <p>{@code expectedVersion} is the version the caller read before it sent the money. The update
 * succeeds only if the application still has this version.</p>
 */
public record CompleteDisbursementCommand(
        UUID loanApplicationId,
        long expectedVersion,
        Instant completedAt) {

    public CompleteDisbursementCommand {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (completedAt == null) {
            throw new IllegalArgumentException("completedAt must not be null");
        }
    }
}
