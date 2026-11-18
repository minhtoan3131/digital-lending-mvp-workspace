package com.digitalbank.lending.saga.loanapplication.api;

public final class ContractOtpVerificationUnavailableException extends RuntimeException {

    public ContractOtpVerificationUnavailableException() {
        super("The service is temporarily unavailable.");
    }
}
