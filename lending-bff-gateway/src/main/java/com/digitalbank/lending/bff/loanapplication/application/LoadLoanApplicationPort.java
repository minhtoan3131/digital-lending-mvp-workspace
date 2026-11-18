package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Loads a checked view for the verified customer without changing the application.
 */
public interface LoadLoanApplicationPort {

    /**
     * @throws LoanApplicationRejectedException for a recognized safe rejection
     * @throws LoanApplicationQueryTimeoutException when the read call times out
     * @throws LoanApplicationQueryUnavailableException when no trusted view is available
     */
    GetLoanApplicationResult load(GetLoanApplicationQuery query);
}
