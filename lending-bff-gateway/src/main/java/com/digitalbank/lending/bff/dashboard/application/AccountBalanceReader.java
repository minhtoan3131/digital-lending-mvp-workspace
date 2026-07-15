package com.digitalbank.lending.bff.dashboard.application;

/**
 * Reads the account balance required to build the Dashboard account summary.
 *
 * <p>This application port does not expose Core Balance HTTP or wire-model details.
 */
public interface AccountBalanceReader {

    /**
     * Reads one usable account balance.
     *
     * @param accountRef the verified account reference
     * @param correlationId the correlation ID sent to the provider
     * @return the balance accepted by the application
     * @throws AccountBalanceUnavailableException if Core Balance data cannot be used
     */
    AvailableBalance read(String accountRef, String correlationId);
}
