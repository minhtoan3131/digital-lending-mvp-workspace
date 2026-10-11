package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Reports that the current loan application state does not allow the operation.
 */
public final class ApplicationStateConflictException extends RuntimeException {

    public ApplicationStateConflictException() {
        super("The application is not in a valid state for this operation.");
    }
}
