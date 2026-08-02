package com.digitalbank.lending.simulator.ekyc;

/**
 * Provider-owned eKYC response. It contains no lending decision.
 */
public record EkycVerificationResponse(
        String verificationCaseId,
        VerificationStatus verificationStatus
) {

    static EkycVerificationResponse verified(EkycVerificationRequest request) {
        return new EkycVerificationResponse(
                "EKYC-" + request.verificationRequestId(),
                VerificationStatus.VERIFIED
        );
    }

    public enum VerificationStatus {
        VERIFIED
    }
}
