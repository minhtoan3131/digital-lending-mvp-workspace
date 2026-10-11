package com.digitalbank.lending.bff.loanapplication.application;

/** Signals a timed-out read, which can be repeated without changing application state. */
public final class LoanApplicationQueryTimeoutException extends RuntimeException {
    public LoanApplicationQueryTimeoutException() {
        super("The service did not respond in time.");
    }
}
