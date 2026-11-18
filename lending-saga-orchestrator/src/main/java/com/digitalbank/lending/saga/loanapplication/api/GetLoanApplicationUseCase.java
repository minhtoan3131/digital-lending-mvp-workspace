package com.digitalbank.lending.saga.loanapplication.api;

public interface GetLoanApplicationUseCase {
    /**
     * @throws LoanApplicationNotFoundException when the application is missing or not owned
     */
    GetLoanApplicationResult get(GetLoanApplicationQuery query);
}
