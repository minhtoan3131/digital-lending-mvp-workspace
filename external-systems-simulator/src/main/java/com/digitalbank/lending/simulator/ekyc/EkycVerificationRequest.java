package com.digitalbank.lending.simulator.ekyc;

import com.digitalbank.lending.simulator.foundation.UnderwritingProviderRequestValidator;

/**
 * Exact request contract accepted by the eKYC verification provider.
 */
public record EkycVerificationRequest(
        String verificationRequestId,
        String applicationReference,
        String customerReference
) {

    public EkycVerificationRequest {
        UnderwritingProviderRequestValidator.requireOperationReference(
                verificationRequestId,
                "EKYC"
        );
        UnderwritingProviderRequestValidator.requireApplicationReference(applicationReference);
        UnderwritingProviderRequestValidator.requireCustomerReference(customerReference);
    }
}
