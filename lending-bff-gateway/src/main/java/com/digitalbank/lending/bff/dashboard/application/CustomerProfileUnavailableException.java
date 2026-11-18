package com.digitalbank.lending.bff.dashboard.application;

/**
 * The Dashboard cannot use the CRM customer profile. The Dashboard service catches it and uses the
 * fallback greeting. The message is safe: no response body, URL, token or customer data.
 */
public final class CustomerProfileUnavailableException extends RuntimeException {

    public CustomerProfileUnavailableException() {
        super("Customer profile is unavailable");
    }
}
