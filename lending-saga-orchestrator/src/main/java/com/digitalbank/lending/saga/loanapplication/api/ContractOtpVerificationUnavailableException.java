package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Reports that contract OTP verification is not available in the current environment.
 */
public final class ContractOtpVerificationUnavailableException extends RuntimeException {

    public ContractOtpVerificationUnavailableException() {
        super("The service is temporarily unavailable.");
    }
}
