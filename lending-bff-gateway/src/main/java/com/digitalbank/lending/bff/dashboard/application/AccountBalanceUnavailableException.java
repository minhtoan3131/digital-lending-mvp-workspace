package com.digitalbank.lending.bff.dashboard.application;

/** Safe result signal for an account balance that cannot be used. */
public final class AccountBalanceUnavailableException extends RuntimeException {

    public AccountBalanceUnavailableException() {
        super("Account balance is unavailable");
    }
}
