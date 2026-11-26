package com.digitalbank.lending.simulator.core;

import java.util.UUID;

/**
 * The exact request body of the core transfer endpoint.
 *
 * <p>The record can only be built with a valid contract. The account number is checked here, but
 * it is never stored or journaled.</p>
 */
public record CoreDisbursementRequest(
        UUID clientTransactionRef,
        String creditAccountRef,
        long transactionAmount,
        String currencyCode) {

    private static final int MAX_CREDIT_ACCOUNT_REF_LENGTH = 64;

    public CoreDisbursementRequest {
        if (clientTransactionRef == null
                || creditAccountRef == null
                || creditAccountRef.isBlank()
                || creditAccountRef.length() > MAX_CREDIT_ACCOUNT_REF_LENGTH
                || transactionAmount <= 0
                || !CoreTransaction.CURRENCY_CODE.equals(currencyCode)) {
            throw CoreProviderRequestException.invalidRequest();
        }
    }
}
