package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Returns the persisted signature result without exposing the OTP.
 *
 * <p>The signing time comes from the application result. A replay must
 * return that same persisted time, not a new controller timestamp.</p>
 */
record InternalContractSignatureResponse(
        UUID loanApplicationId,
        String contractVersion,
        boolean contractSigned,
        Instant contractSignedAt) {

    static InternalContractSignatureResponse from(SignLoanContractResult result) {
        return new InternalContractSignatureResponse(
                result.loanApplicationId(),
                result.contractVersion(),
                result.contractSigned(),
                result.contractSignedAt());
    }
}
