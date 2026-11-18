package com.digitalbank.lending.saga.loanapplication.api;

/**
 * One neutral result for both a missing application and an ownership mismatch.
 */
public final class LoanApplicationNotFoundException extends RuntimeException {
    public LoanApplicationNotFoundException() {
        super("The requested resource was not found.");
    }
}
