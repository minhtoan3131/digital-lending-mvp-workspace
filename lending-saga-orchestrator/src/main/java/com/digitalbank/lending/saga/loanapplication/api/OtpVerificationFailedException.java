package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Reports a rejected contract signing OTP without revealing the presented value.
 */
public final class OtpVerificationFailedException extends RuntimeException {

    public OtpVerificationFailedException() {
        super("The OTP could not be verified.");
    }
}
