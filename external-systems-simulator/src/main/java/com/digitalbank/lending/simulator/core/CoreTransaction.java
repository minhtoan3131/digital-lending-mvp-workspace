package com.digitalbank.lending.simulator.core;

import java.time.Instant;
import java.util.UUID;

/**
 * The first outcome of a Core transfer. Only a booked transfer has a host ID and booking time.
 * A rejected transfer has a rejection code and rejection time. Account numbers are not stored.
 */
public record CoreTransaction(
        UUID clientTransactionRef,
        String hostTransactionId,
        Status status,
        long transactionAmount,
        String currencyCode,
        Instant bookedAt,
        String rejectionCode,
        Instant rejectedAt) {

    public static final int MAX_HOST_TRANSACTION_ID_LENGTH = 64;
    public static final int MAX_REJECTION_CODE_LENGTH = 32;

    public static final String CURRENCY_CODE = "704";

    public enum Status {
        BOOKED,
        REJECTED
    }

    public CoreTransaction {
        if (clientTransactionRef == null) {
            throw new IllegalArgumentException("clientTransactionRef must not be null");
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
        switch (status) {
            case BOOKED -> validateBooking(hostTransactionId, bookedAt, rejectionCode, rejectedAt);
            case REJECTED ->
                    validateRejection(hostTransactionId, bookedAt, rejectionCode, rejectedAt);
        }
    }

    private static void validateBooking(
            String hostTransactionId, Instant bookedAt, String rejectionCode, Instant rejectedAt) {
        if (hostTransactionId == null || hostTransactionId.isBlank()) {
            throw new IllegalArgumentException("hostTransactionId must not be blank");
        }
        if (hostTransactionId.length() > MAX_HOST_TRANSACTION_ID_LENGTH) {
            throw new IllegalArgumentException("hostTransactionId is too long");
        }
        if (bookedAt == null) {
            throw new IllegalArgumentException("bookedAt must not be null");
        }
        if (rejectionCode != null || rejectedAt != null) {
            throw new IllegalArgumentException("A booked transfer cannot have rejection data");
        }
    }

    private static void validateRejection(
            String hostTransactionId, Instant bookedAt, String rejectionCode, Instant rejectedAt) {
        if (hostTransactionId != null || bookedAt != null) {
            throw new IllegalArgumentException("A rejected transfer cannot have booking data");
        }
        if (rejectionCode == null || rejectionCode.isBlank()) {
            throw new IllegalArgumentException("rejectionCode must not be blank");
        }
        if (rejectionCode.length() > MAX_REJECTION_CODE_LENGTH) {
            throw new IllegalArgumentException("rejectionCode is too long");
        }
        if (rejectedAt == null) {
            throw new IllegalArgumentException("rejectedAt must not be null");
        }
    }
}
