package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Reports the contract signature state persisted by the Saga.
 */
public record SignLoanContractResult(
        UUID loanApplicationId,
        String contractVersion,
        boolean contractSigned,
        Instant contractSignedAt) {

    /**
     * Creates a result only from a complete persisted signature tuple.
     *
     * @param application canonical data reloaded from the store
     * @return signing result containing the persisted version and timestamp
     */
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
