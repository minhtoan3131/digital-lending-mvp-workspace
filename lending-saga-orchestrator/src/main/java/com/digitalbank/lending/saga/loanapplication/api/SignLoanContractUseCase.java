package com.digitalbank.lending.saga.loanapplication.api;

public interface SignLoanContractUseCase {

    /**
     * Applies the ownership, state, replay, OTP and concurrency rules.
     */
    SignLoanContractResult sign(SignLoanContractCommand command);
}
