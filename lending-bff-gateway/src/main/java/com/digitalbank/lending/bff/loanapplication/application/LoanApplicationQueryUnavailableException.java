package com.digitalbank.lending.bff.loanapplication.application;

/** Signals that no complete, trusted application view could be obtained. */
public final class LoanApplicationQueryUnavailableException extends RuntimeException {
    public LoanApplicationQueryUnavailableException() {
        super("The service is temporarily unavailable.");
    }
}
