package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

public record SignLoanContractResult(
        UUID loanApplicationId,
        String contractVersion,
        boolean contractSigned,
        Instant contractSignedAt) {

    public static SignLoanContractResult from(LoanApplicationData application) {
        if (application == null || !application.contractSigned()) {
            throw new IllegalArgumentException("application must contain a signed contract");
        }
        return new SignLoanContractResult(
                application.loanApplicationId(),
                application.contractVersion(),
                true,
                application.contractSignedAt());
    }
}
