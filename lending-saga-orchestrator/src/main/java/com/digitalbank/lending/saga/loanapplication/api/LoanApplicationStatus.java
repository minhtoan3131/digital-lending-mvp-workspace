package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Lists the canonical business states of a loan application.
 *
 * <p>These values describe the loan business flow. They are different from
 * idempotency processing states. A newly accepted submission starts in
 * {@link #PENDING_EVALUATION}.</p>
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
