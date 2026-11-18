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
     */
    SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command);
}

