package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * Why the core result is unknown. The reason is only for logs. It is not saved.
 */
public enum CoreDisbursementUnknownReason {
    TIMEOUT,
    TRANSPORT_FAILURE,
    PROVIDER_REJECTED,
    PROVIDER_ERROR,
    INVALID_RESPONSE,
    /** The status check found no transfer with this ID. It does not prove that none was sent. */
    NOT_FOUND,
    /** The status check could not get a service token. */
    TOKEN_UNAVAILABLE
}
