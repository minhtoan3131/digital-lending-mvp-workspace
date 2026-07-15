package com.digitalbank.lending.bff.dashboard.application;

/**
 * Signals that the Dashboard cannot use the Core Balance response.
 *
 * <p>The exception has a safe message and does not contain provider response
 * bodies, URLs, tokens, or account data. Full Core Balance fallback behavior
 * is outside VS-01.
 */
public final class AccountBalanceUnavailableException extends RuntimeException {

    /**
     * Creates the safe account-balance-unavailable signal.
     */
    public AccountBalanceUnavailableException() {
        super("Account balance is unavailable");
    }
}
