package com.digitalbank.lending.bff.dashboard.application;

/**
 * Application port for the account balance. It hides Core Balance HTTP and wire details.
 */
public interface AccountBalanceReader {

    /**
     * @throws AccountBalanceUnavailableException if Core Balance data cannot be used
     */
    AvailableBalance read(String accountRef, String correlationId);
}
