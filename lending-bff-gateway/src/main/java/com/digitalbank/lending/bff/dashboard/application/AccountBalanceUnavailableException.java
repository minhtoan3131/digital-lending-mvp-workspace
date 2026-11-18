package com.digitalbank.lending.bff.dashboard.application;

/**
 * The Dashboard cannot use the Core Balance response. The message is safe: no response body, URL,
 * token or account data.
 */
public final class AccountBalanceUnavailableException extends RuntimeException {

    public AccountBalanceUnavailableException() {
        super("Account balance is unavailable");
    }
}
