package com.digitalbank.lending.bff.dashboard.application;

/**
 * Application port for the customer profile. It hides CRM HTTP and wire details.
 */
public interface CustomerProfileReader {

    /**
     * @throws CustomerProfileUnavailableException if CRM data cannot be used
     */
    CustomerProfile read(String customerNo, String correlationId);
}
