package com.digitalbank.lending.bff.loanapplication.application;

public interface SignLoanContractUseCase {
    SignLoanContractResult sign(SignLoanContractCommand command);
}
