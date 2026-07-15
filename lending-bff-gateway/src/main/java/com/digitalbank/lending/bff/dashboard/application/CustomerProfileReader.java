package com.digitalbank.lending.bff.dashboard.application;

/**
 * Reads the customer profile required to build the Dashboard greeting.
 *
 * <p>This application port does not expose CRM HTTP or wire-model details.
 */
public interface CustomerProfileReader {

    /**
     * Reads one usable customer profile.
     *
     * @param customerNo the verified customer number used by CRM
     * @param correlationId the correlation ID sent to the provider
     * @return the customer profile accepted by the application
     * @throws CustomerProfileUnavailableException if CRM data cannot be used
     */
    CustomerProfile read(String customerNo, String correlationId);
}
