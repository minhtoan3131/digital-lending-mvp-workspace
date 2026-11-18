package com.digitalbank.lending.saga.loanapplication.api;

public final class ApplicationStateConflictException extends RuntimeException {

    public ApplicationStateConflictException() {
        super("The application is not in a valid state for this operation.");
    }
}
