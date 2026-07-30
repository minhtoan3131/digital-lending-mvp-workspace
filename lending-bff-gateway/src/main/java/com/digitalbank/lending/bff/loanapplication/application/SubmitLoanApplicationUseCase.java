package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Defines the BFF use case for submitting one loan application.
 */
public interface SubmitLoanApplicationUseCase {

    /**
     * Submits a normalized application to the system that owns its state.
     *
     * @param command verified and normalized submission data
     * @return the accepted application result
     */
    SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command);
}

