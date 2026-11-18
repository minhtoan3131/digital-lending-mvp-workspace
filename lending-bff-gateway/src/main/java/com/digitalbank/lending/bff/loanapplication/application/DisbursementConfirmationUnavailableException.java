package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Means BFF has no trusted result from Saga.
 *
 * <p>Saga may have saved the confirmation. The caller must send the same idempotency key again.</p>
 */
public final class DisbursementConfirmationUnavailableException extends RuntimeException {

    public DisbursementConfirmationUnavailableException() {
        super("The service is temporarily unavailable.");
    }
}
