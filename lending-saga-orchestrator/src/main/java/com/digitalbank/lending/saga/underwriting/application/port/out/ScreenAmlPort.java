package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;

/**
 * Output port for screening loan applications against Anti-Money Laundering (AML) watchlists.
 *
 * <p>Calls the external AML provider to check if the customer poses compliance or financial crime risks.</p>
 */
public interface ScreenAmlPort {

    /**
     * Performs AML screening for a loan application.
     *
     * @param context Identity and tracing context for the underwriting process.
     * @return The canonical AML result ({@code CLEAR}, {@code REJECT}, or {@code UNCERTAIN}).
     */
    AmlAssessment screen(UnderwritingProviderContext context);
}

