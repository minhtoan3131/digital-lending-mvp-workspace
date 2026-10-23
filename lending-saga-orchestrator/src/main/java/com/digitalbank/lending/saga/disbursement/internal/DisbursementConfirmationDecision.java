package com.digitalbank.lending.saga.disbursement.internal;

/**
 * Describes whether canonical application data permits disbursement confirmation.
 *
 * <p>The decision is independent of HTTP error codes and audit event types.
 * Future orchestration maps a rejected decision to the approved public error and
 * required security audit vocabulary.</p>
 */
enum DisbursementConfirmationDecision {
    ALLOWED,
    APPLICATION_NOT_APPROVED,
    CONTRACT_NOT_SIGNED,
    APPROVED_AMOUNT_MISMATCH
}
