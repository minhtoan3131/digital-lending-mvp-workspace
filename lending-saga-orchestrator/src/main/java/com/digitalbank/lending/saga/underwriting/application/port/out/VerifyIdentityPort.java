package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;

/**
 * Output port for verifying customer identity through the eKYC service.
 *
 * <p>Validates applicant identity details against eKYC provider records.</p>
 */
public interface VerifyIdentityPort {

    /**
     * Verifies customer identity for a loan application.
     *
     * @param context Identity and tracing context for the underwriting process.
     * @return The canonical identity result ({@code VERIFIED} or {@code UNCERTAIN}).
     */
    IdentityAssessment verify(UnderwritingProviderContext context);
}