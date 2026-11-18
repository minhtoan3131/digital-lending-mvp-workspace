package com.digitalbank.lending.saga.disbursement.domain;

public enum DisbursementConfirmationDecision {
    ALLOWED,
    APPLICATION_NOT_APPROVED,
    CONTRACT_NOT_SIGNED,
    APPROVED_AMOUNT_MISMATCH
}
