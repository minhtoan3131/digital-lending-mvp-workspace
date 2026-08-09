package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Signals that an underwriting decision lost its application state/version guard.
 * Indicates optimistic locking conflict or invalid initial application state.
 */
public final class StaleLoanApplicationDecisionException extends RuntimeException {

    public StaleLoanApplicationDecisionException() {
        super("The loan application can no longer accept this underwriting decision");
    }
}

