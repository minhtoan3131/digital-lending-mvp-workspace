package com.digitalbank.lending.saga.disbursement.domain;

/**
 * The fee for one disbursement. The amount is a whole number of VND.
 */
public record DisbursementFee(long amount, String currency) {

    public static final String CURRENCY = "VND";

    public DisbursementFee {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        if (!CURRENCY.equals(currency)) {
            throw new IllegalArgumentException("currency must be VND");
        }
    }
}
