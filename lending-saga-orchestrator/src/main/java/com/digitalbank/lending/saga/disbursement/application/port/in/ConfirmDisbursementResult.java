package com.digitalbank.lending.saga.disbursement.application.port.in;

public record ConfirmDisbursementResult(DisbursementAcceptance acceptance, boolean replayed) {

    public ConfirmDisbursementResult {
        if (acceptance == null) {
            throw new IllegalArgumentException("acceptance must not be null");
        }
    }
}
