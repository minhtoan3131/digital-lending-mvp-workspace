package com.digitalbank.lending.bff.dashboard.application;

/**
 * Signals that the Dashboard cannot use the CRM customer profile.
 *
 * <p>The exception has a safe message and does not contain provider response
 * bodies, URLs, tokens, or customer data. The Dashboard application catches
 * this signal and returns the fallback greeting.
 */public final class CustomerProfileUnavailableException extends RuntimeException {

    /**
     * Creates the safe CRM-unavailable signal.
     */
    public CustomerProfileUnavailableException() {
        super("Customer profile is unavailable");
    }
}
