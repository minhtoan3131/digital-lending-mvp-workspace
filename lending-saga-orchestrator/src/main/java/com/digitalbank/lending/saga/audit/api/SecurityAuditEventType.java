package com.digitalbank.lending.saga.audit.api;

/**
 * Identifies the security behavior recorded by the canonical Saga audit.
 *
 * <p>Each value has a stable meaning. Callers must choose a known value
 * instead of storing a free-text event name.</p>
 */
public enum SecurityAuditEventType {
    RESOURCE_OWNERSHIP_VIOLATION,
    APPLICATION_STATE_GUARD_REJECTED,
    APPROVED_AMOUNT_TAMPERING,
    BACKEND_AUTHORITATIVE_FIELD_REJECTED
}
