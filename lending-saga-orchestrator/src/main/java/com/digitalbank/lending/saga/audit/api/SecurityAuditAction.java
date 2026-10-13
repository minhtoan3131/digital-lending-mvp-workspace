package com.digitalbank.lending.saga.audit.api;

/**
 * Identifies the customer operation that was rejected.
 */
public enum SecurityAuditAction {
    READ_APPLICATION,
    SIGN_CONTRACT,
    CONFIRM_DISBURSEMENT,
    SUBMIT_APPLICATION
}
