package com.digitalbank.lending.simulator.core;

import java.time.Instant;

/**
 * Core Balance wire response.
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
