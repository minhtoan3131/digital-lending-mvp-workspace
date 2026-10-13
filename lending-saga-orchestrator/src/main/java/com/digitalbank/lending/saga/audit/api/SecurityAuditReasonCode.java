package com.digitalbank.lending.saga.audit.api;

/**
 * Identifies the stable reason for rejecting a security-sensitive operation.
 *
 * <p>The reason is intentionally an allowlisted code. It must never contain
 * exception text, request data, tokens, OTP values, or customer CIF values.</p>
 */
public enum SecurityAuditReasonCode {
    OWNERSHIP_MISMATCH,
    APPLICATION_NOT_APPROVED,
    CONTRACT_NOT_SIGNED,
    CONTRACT_VERSION_CONFLICT,
    APPROVED_AMOUNT_MISMATCH,
    BACKEND_AUTHORITATIVE_FIELD_PRESENT
}
