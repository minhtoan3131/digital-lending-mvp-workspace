package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Values for a guarded start of disbursement.
 *
 * <p>{@code expectedVersion} is the version the caller read before it checked the rules. The update
 * succeeds only if the application still has this version.</p>
 */
public record StartDisbursementCommand(
        UUID loanApplicationId,
        long expectedVersion,
        Instant startedAt) {

    public StartDisbursementCommand {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (startedAt == null) {
            throw new IllegalArgumentException("startedAt must not be null");
        }
    }
}
