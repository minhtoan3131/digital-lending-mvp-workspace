package com.digitalbank.lending.simulator.aml;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;

/**
 * Exact request contract accepted by the AML screening provider.
 */
public record AmlScreeningRequest(
        String screeningRequestId,
        String applicationReference,
        String customerReference
) {

    public AmlScreeningRequest {
        UnderwritingProviderRequestValidator.requireOperationReference(screeningRequestId, "AML");
        UnderwritingProviderRequestValidator.requireApplicationReference(applicationReference);
        UnderwritingProviderRequestValidator.requireCustomerReference(customerReference);
    }
}

