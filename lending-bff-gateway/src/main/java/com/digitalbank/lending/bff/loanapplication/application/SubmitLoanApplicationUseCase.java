package com.digitalbank.lending.bff.loanapplication.application;

public interface SubmitLoanApplicationUseCase {

    SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command);
}

