package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Business states of a loan application. They are different from idempotency states. A new
 * submission starts in {@link #PENDING_EVALUATION}.
 */
public enum LoanApplicationStatus {
    PENDING_EVALUATION,
    MANUAL_REVIEW,
    APPROVED,
    DISBURSING,
    DISBURSED,
    DISBURSEMENT_FAILED,
    REJECTED;

    /**
     * Returns whether the customer has confirmed a disbursement. In these states the application
     * always has exactly one disbursement transaction, because confirming the disbursement stores
     * the transaction and this status in the same database transaction.
     */
    public boolean hasDisbursementTransaction() {
        return this == DISBURSING || this == DISBURSED || this == DISBURSEMENT_FAILED;
    }
}
