package com.digitalbank.lending.simulator.core;

import java.time.Instant;
import java.util.UUID;

/**
 * A core transaction that the Simulator booked. The account number is never kept here.
 */
public record CoreTransaction(
        UUID clientTransactionRef,
        String hostTransactionId,
        Status status,
        long transactionAmount,
        String currencyCode,
        Instant bookedAt
) {

    public static final int MAX_HOST_TRANSACTION_ID_LENGTH = 64;

    public static final String CURRENCY_CODE = "704";

    public enum Status {
        BOOKED
    }

    public CoreTransaction {
        if (clientTransactionRef == null) {
            throw new IllegalArgumentException("clientTransactionRef must not be null");
        }
        if (hostTransactionId == null || hostTransactionId.isBlank()) {
            throw new IllegalArgumentException("hostTransactionId must not be blank");
        }
        if (hostTransactionId.length() > MAX_HOST_TRANSACTION_ID_LENGTH) {
            throw new IllegalArgumentException("hostTransactionId is too long");
        }
        if (status == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        if (transactionAmount <= 0) {
            throw new IllegalArgumentException("transactionAmount must be positive");
        }
        if (!CURRENCY_CODE.equals(currencyCode)) {
            throw new IllegalArgumentException("currencyCode must be 704");
        }
        if (bookedAt == null) {
            throw new IllegalArgumentException("bookedAt must not be null");
        }
    }
}
