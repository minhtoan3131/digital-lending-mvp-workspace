package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;

/**
 * Loads the customer credit report from the Credit Information Center (CIC).
 */
public interface LoadCreditAssessmentPort {

    CreditAssessment load(UnderwritingProviderContext context);
}
