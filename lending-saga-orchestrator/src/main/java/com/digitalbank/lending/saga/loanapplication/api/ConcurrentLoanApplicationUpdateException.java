package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Reports that another request changed the application before signing completed.
 */
public final class ConcurrentLoanApplicationUpdateException extends RuntimeException {

    public ConcurrentLoanApplicationUpdateException() {
        super("The application was updated by another request.");
    }
}
