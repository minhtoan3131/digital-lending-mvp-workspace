package com.digitalbank.lending.bff.loanapplication.application;

public interface GetLoanApplicationUseCase {
    GetLoanApplicationResult get(GetLoanApplicationQuery query);
}
