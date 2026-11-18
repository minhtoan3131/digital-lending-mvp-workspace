package com.digitalbank.lending.saga.audit.api;

/**
 * Stable reason for rejecting a security-sensitive operation.
 *
 * <p>It is an allowed code and must never hold exception text, request data, tokens, OTP values or
 * CIF values.</p>
 */
public enum SecurityAuditReasonCode {
    OWNERSHIP_MISMATCH,
    APPLICATION_NOT_APPROVED,
    CONTRACT_NOT_SIGNED,
    CONTRACT_VERSION_CONFLICT,
    APPROVED_AMOUNT_MISMATCH,
    BACKEND_AUTHORITATIVE_FIELD_PRESENT
}
