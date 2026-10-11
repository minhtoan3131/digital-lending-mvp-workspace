package com.digitalbank.lending.bff.loanapplication.application;

/** Provides the application entry point for reading one owned application. */
public interface GetLoanApplicationUseCase {
    GetLoanApplicationResult get(GetLoanApplicationQuery query);
}
