package com.digitalbank.lending.saga.loanapplication.api;

public record SubmitApplicationResult(SubmitApplicationAcceptance acceptance, boolean replayed) {

    public SubmitApplicationResult {
        if (acceptance == null) {
            throw new IllegalArgumentException("acceptance must not be null");
        }
    }
}

