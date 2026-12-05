package com.digitalbank.lending.saga.disbursement.application.port.out;

public enum FeeRefundRetryReason {
    TIMEOUT,
    UNAVAILABLE,
    TOKEN_UNAVAILABLE,
    UNEXPECTED_STATUS,
    INVALID_RESPONSE
}
