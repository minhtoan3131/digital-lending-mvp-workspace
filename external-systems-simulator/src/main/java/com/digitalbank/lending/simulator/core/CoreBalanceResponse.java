package com.digitalbank.lending.simulator.core;

import java.time.Instant;

/**
 * Core Balance wire response returned by the Simulator.
 *
 * @param accountRef the provider account reference
 * @param accountState the provider account state
 * @param availableFunds the funds available to the customer
 * @param ledgerBalance the account ledger balance
 * @param currencyNumeric the ISO numeric currency code
 * @param asOf the time represented by the balance fixture
 */
public record CoreBalanceResponse(
        String accountRef,
        String accountState,
        long availableFunds,
        long ledgerBalance,
        String currencyNumeric,
        Instant asOf
) {
}
