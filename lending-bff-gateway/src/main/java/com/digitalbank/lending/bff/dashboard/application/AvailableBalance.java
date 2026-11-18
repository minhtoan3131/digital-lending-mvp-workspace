package com.digitalbank.lending.bff.dashboard.application;

/**
 * Account balance accepted by the Dashboard. The amount must not be negative.
 */
public record AvailableBalance(
        String accountRef,
        long amount,
        String currency
) {
    public AvailableBalance {
        if (accountRef == null || accountRef.isBlank()) {
            throw new IllegalArgumentException("accountRef must not be blank");
        }
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency must not be blank");
        }
    }
}
