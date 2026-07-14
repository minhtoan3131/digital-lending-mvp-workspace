package com.digitalbank.lending.bff.dashboard.application;

/** Safe result signal for a customer profile that cannot be used. */
public final class CustomerProfileUnavailableException extends RuntimeException {

    public CustomerProfileUnavailableException() {
        super("Customer profile is unavailable");
    }
}
