package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import java.time.Instant;
import java.util.UUID;

/**
 * The persisted signature result. It never contains the OTP.
 *
 * <p>A replay must return the same persisted signing time, not a new timestamp.</p>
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
