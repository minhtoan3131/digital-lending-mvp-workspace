package com.digitalbank.lending.saga.disbursement.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One disbursement ticket for one loan application.
 *
 * <p>The ticket has no amount. The amount to pay out is always the approved
 * amount stored on the loan application.
 *
 * <p>The fee operation ID is created once with the ticket and never changes.
 * It is not the idempotency key sent by the customer.
 *
 * @param disbursementTransactionId ID of this ticket (UUID v4)
 * @param loanApplicationId         the loan application this ticket belongs to (UUID v4)
 * @param executionStatus           technical state of the ticket
 * @param feeOperationId            fixed ID for the fee step (UUID v4)
 * @param correlationId             trace ID used by later background calls (UUID v4)
 * @param version                   optimistic locking version
 * @param createdAt                 creation time
 * @param updatedAt                 last update time
 */
public record DisbursementTransaction(
        UUID disbursementTransactionId,
        UUID loanApplicationId,
        DisbursementExecutionStatus executionStatus,
        UUID feeOperationId,
        UUID correlationId,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public DisbursementTransaction {
        requireUuidV4(disbursementTransactionId, "disbursementTransactionId");
        requireUuidV4(loanApplicationId, "loanApplicationId");
        requireUuidV4(feeOperationId, "feeOperationId");
        requireUuidV4(correlationId, "correlationId");
        requireNonNull(executionStatus, "executionStatus");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
    }

    /**
     * Creates a new ticket in {@code INIT} state with version 0.
     */
    public static DisbursementTransaction initial(
            UUID disbursementTransactionId,
            UUID loanApplicationId,
            UUID feeOperationId,
            UUID correlationId,
            Instant now) {
        return new DisbursementTransaction(
                disbursementTransactionId,
                loanApplicationId,
                DisbursementExecutionStatus.INIT,
                feeOperationId,
                correlationId,
                0,
                now,
                now);
    }

    private static void requireUuidV4(UUID value, String field) {
        requireNonNull(value, field);
        if (value.version() != 4) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
    }

    private static void requireNonNull(Object value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
    }
}
