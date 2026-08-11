package com.digitalbank.lending.simulator.cic;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;

/**
 * Exact request contract accepted by the CIC credit report provider.
 */
public record CicCreditReportRequest(
        String inquiryRequestId,
        String applicationReference,
        String customerReference
) {

    public CicCreditReportRequest {
        UnderwritingProviderRequestValidator.requireOperationReference(inquiryRequestId, "CIC");
        UnderwritingProviderRequestValidator.requireApplicationReference(applicationReference);
        UnderwritingProviderRequestValidator.requireCustomerReference(customerReference);
    }
}

