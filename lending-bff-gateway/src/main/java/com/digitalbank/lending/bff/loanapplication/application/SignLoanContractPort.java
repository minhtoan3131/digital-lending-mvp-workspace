package com.digitalbank.lending.bff.loanapplication.application;

/** Provides one signing attempt without automatic retries. */
public interface SignLoanContractPort {

    /**
     * Sends an exact version and a transient OTP to the signing authority.
     *
     * @return the checked persisted result for the requested application and version
     * @throws LoanApplicationRejectedException for a recognized safe rejection
     * @throws ContractSigningUnavailableException when no trusted result is received;
     *         the caller must not assume that signing did not commit
     */
    SignLoanContractResult sign(SignLoanContractCommand command);
}
