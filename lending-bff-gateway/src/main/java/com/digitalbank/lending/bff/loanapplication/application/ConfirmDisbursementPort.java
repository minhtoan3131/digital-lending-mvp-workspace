package com.digitalbank.lending.bff.loanapplication.application;

/** Sends one disbursement confirmation to Saga. It never retries. */
public interface ConfirmDisbursementPort {

    /**
     * @return the checked answer of Saga
     * @throws LoanApplicationRejectedException when Saga rejects the request with a known error
     * @throws DisbursementConfirmationUnavailableException when BFF has no trusted answer; this
     *         does not prove that Saga saved nothing
     */
    ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command);
}
