package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;

/**
 * Output port for querying customer credit history from the Credit Information Center (CIC).
 *
 * <p>Retrieves the credit report to evaluate the applicant's creditworthiness.</p>
 */
public interface LoadCreditAssessmentPort {

    /**
     * Fetches the credit assessment for a loan application.
     *
     * @param context Identity and tracing context for the underwriting process.
     * @return The canonical credit result ({@code ACCEPTABLE} or {@code UNCERTAIN}).
     */
    CreditAssessment load(UnderwritingProviderContext context);
}
