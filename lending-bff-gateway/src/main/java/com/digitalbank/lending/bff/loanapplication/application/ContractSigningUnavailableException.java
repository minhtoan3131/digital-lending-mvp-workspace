package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Signals that no trusted signing result was received.
 *
 * <p>This failure does not prove that Saga rolled back or that the application
 * remains unsigned. A later caller request must keep the same contract version.</p>
 */
public final class ContractSigningUnavailableException extends RuntimeException {
    public ContractSigningUnavailableException() {
        super("The service is temporarily unavailable.");
    }
}
