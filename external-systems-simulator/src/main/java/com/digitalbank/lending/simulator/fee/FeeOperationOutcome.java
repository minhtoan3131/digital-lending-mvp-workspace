package com.digitalbank.lending.simulator.fee;

import java.time.Instant;
import java.util.UUID;

/**
 * The stored result of one fee collection. The transaction reference exists only when the fee
 * was collected. The account number is never kept here.
 */
public record FeeOperationOutcome(
        UUID feeOperationId,
        UUID applicationReference,
        Outcome outcome,
        String transactionReference,
        long feeAmount,
        String currency,
        Instant recordedAt
) {

    public static final int MAX_TRANSACTION_REFERENCE_LENGTH = 64;
    public static final String CURRENCY = "VND";

    public enum Outcome {
        COLLECTED,
        DECLINED
    }

    public FeeOperationOutcome {
        if (feeOperationId == null) {
            throw new IllegalArgumentException("feeOperationId must not be null");
        }
        if (applicationReference == null) {
            throw new IllegalArgumentException("applicationReference must not be null");
        }
        if (outcome == null) {
            throw new IllegalArgumentException("outcome must not be null");
        }
        if (outcome == Outcome.COLLECTED) {
            if (transactionReference == null || transactionReference.isBlank()) {
                throw new IllegalArgumentException(
                        "transactionReference is required when the fee is collected");
            }
            if (transactionReference.length() > MAX_TRANSACTION_REFERENCE_LENGTH) {
                throw new IllegalArgumentException("transactionReference is too long");
            }
        } else if (transactionReference != null) {
            throw new IllegalArgumentException(
                    "transactionReference must be empty when the fee is declined");
        }
        if (feeAmount <= 0) {
            throw new IllegalArgumentException("feeAmount must be positive");
        }
        if (!CURRENCY.equals(currency)) {
            throw new IllegalArgumentException("currency must be VND");
        }
        if (recordedAt == null) {
            throw new IllegalArgumentException("recordedAt must not be null");
        }
    }
}
