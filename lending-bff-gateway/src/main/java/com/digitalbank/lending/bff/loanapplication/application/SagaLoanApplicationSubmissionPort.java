package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Defines the outbound operation used to submit an application to Saga.
 *
 * <p>The interface contains no HTTP, token, or Saga wire-model type. The
 * outbound adapter owns those technical details.</p>
 */
public interface SagaLoanApplicationSubmissionPort {

    /**
     * Sends one submission to Saga without automatic retry.
     *
     * @param command verified and normalized submission data
     * @return a checked and mapped Saga acceptance
     */
    SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command);
}

