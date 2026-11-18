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
    REJECTED
}
