package com.digitalbank.lending.saga.disbursement.domain;

/**
 * Technical state of one disbursement transaction.
 *
 * <p>A new transaction starts in {@code INIT}. Later states are used by
 * the background processing that comes after the customer confirms.
 */
public enum DisbursementExecutionStatus {
    INIT,
    FEE_COLLECTED,
    CORE_DISBURSING,
    CORE_TIMEOUT_UNKNOWN,
    COMPLETED,
    FAILED
}
