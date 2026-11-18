package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;

/**
 * Verifies customer identity through the eKYC service.
 */
public interface VerifyIdentityPort {

    IdentityAssessment verify(UnderwritingProviderContext context);
}