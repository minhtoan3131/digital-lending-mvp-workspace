package com.digitalbank.lending.bff.loanapplication.application;

/** Provides the application entry point for signing one contract version. */
public interface SignLoanContractUseCase {
    SignLoanContractResult sign(SignLoanContractCommand command);
}
