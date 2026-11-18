package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;

/**
 * Screens a customer against Anti-Money Laundering (AML) watchlists.
 */
public interface ScreenAmlPort {

    AmlAssessment screen(UnderwritingProviderContext context);
}

