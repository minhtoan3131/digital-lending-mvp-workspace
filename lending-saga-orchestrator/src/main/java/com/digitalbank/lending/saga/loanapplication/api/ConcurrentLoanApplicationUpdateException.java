package com.digitalbank.lending.saga.loanapplication.api;

public final class ConcurrentLoanApplicationUpdateException extends RuntimeException {

    public ConcurrentLoanApplicationUpdateException() {
        super("The application was updated by another request.");
    }
}
