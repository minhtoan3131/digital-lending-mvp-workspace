package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Signals that BFF could not obtain a usable submit result from Saga.
 *
 * <p>The exception intentionally contains no raw response body, HTTP client
 * message, token, SQL detail, or customer data.</p>
 */
public final class SubmissionUnavailableException extends RuntimeException {

    public SubmissionUnavailableException() {
        super("Loan application submission is unavailable");
    }
}

