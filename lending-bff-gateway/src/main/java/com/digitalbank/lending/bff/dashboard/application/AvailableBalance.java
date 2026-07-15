package com.digitalbank.lending.bff.dashboard.application;

/**
 * Account balance data accepted by the Dashboard application.
 *
 * @param accountRef the non-blank account reference
 * @param amount     the available amount, which must not be negative
 * @param currency   the non-blank alphabetic currency code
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
