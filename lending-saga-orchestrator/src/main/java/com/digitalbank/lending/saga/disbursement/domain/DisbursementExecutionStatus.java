package com.digitalbank.lending.saga.disbursement.domain;

/**
 * Technical state of one disbursement transaction. A new transaction starts in {@code INIT}.
 */
public enum DisbursementExecutionStatus {
    INIT,
    FEE_COLLECTED,
    CORE_DISBURSING,
    CORE_TIMEOUT_UNKNOWN,
    FEE_REFUNDING,
    COMPLETED,
    FAILED
}
