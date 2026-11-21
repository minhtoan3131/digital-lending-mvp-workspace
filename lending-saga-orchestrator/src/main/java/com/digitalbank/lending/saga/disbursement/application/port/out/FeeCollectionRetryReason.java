package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * Why a fee collection must be tried again later.
 */
public enum FeeCollectionRetryReason {
    TIMEOUT,
    UNAVAILABLE,
    TOKEN_UNAVAILABLE,
    UNEXPECTED_STATUS,
    INVALID_RESPONSE
}
