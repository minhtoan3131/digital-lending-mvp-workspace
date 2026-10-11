package com.digitalbank.lending.saga.loanapplication.api;

public interface GetLoanApplicationUseCase {
    /**
     * Loads one application by its ID and trusted customer identity.
     *
     * @param query validated application ID, customer identity, and correlation ID
     * @return public-safe application data
     * @throws LoanApplicationNotFoundException when the application is missing or not owned
     */
    GetLoanApplicationResult get(GetLoanApplicationQuery query);
}
