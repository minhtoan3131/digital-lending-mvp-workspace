package com.digitalbank.lending.simulator.ekyc;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;

/**
 * Exact request contract of the eKYC provider.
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
