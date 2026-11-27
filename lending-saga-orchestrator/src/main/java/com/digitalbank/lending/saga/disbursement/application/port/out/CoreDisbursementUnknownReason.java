package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * Why the core result is unknown. The reason is only for logs. It is not saved.
 */
public enum CoreDisbursementUnknownReason {
    TIMEOUT,
    TRANSPORT_FAILURE,
    PROVIDER_REJECTED,
    PROVIDER_ERROR,
    INVALID_RESPONSE
}
