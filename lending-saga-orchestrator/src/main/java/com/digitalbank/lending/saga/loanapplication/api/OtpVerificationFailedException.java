package com.digitalbank.lending.saga.loanapplication.api;

public final class OtpVerificationFailedException extends RuntimeException {

    public OtpVerificationFailedException() {
        super("The OTP could not be verified.");
    }
}
