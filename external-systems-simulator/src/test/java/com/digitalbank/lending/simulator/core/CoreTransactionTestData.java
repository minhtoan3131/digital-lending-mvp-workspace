package com.digitalbank.lending.simulator.core;

import java.time.Instant;
import java.util.UUID;

public final class CoreTransactionTestData {

    public static final Instant BOOKED_AT = Instant.parse("2026-11-21T08:30:00Z");
    public static final long TRANSACTION_AMOUNT = 50_000_000L;
    public static final String HOST_TRANSACTION_ID = "CORE-7d0f3b0a2c9e4f51";

    private CoreTransactionTestData() {
    }

    public static CoreTransaction booked(UUID clientTransactionRef) {
        return booked(clientTransactionRef, HOST_TRANSACTION_ID, TRANSACTION_AMOUNT);
    }

    public static CoreTransaction booked(
            UUID clientTransactionRef,
            String hostTransactionId,
            long transactionAmount
    ) {
        return new CoreTransaction(
                clientTransactionRef,
                hostTransactionId,
                CoreTransaction.Status.BOOKED,
                transactionAmount,
                CoreTransaction.CURRENCY_CODE,
                BOOKED_AT,
                null,
                null);
    }
}
