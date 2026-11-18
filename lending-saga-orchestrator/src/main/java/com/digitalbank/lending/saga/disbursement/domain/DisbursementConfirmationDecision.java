package com.digitalbank.lending.saga.disbursement.domain;

/**
 * Result of the disbursement confirmation check: allowed, or the reason it is rejected.
 */
public enum DisbursementConfirmationDecision {
    ALLOWED,
    APPLICATION_NOT_APPROVED,
    CONTRACT_NOT_SIGNED,
    APPROVED_AMOUNT_MISMATCH
}
