package com.digitalbank.lending.saga.loanapplication.api;

/**
 * An underwriting decision lost its version or state guard (optimistic lock conflict or wrong
 * initial state).
 */
public final class StaleLoanApplicationDecisionException extends RuntimeException {

    public StaleLoanApplicationDecisionException() {
        super("The loan application can no longer accept this underwriting decision");
    }
}

