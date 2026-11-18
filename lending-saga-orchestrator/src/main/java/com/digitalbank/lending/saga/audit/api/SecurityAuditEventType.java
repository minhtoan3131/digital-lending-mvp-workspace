package com.digitalbank.lending.saga.audit.api;

public enum SecurityAuditEventType {
    RESOURCE_OWNERSHIP_VIOLATION,
    APPLICATION_STATE_GUARD_REJECTED,
    APPROVED_AMOUNT_TAMPERING,
    BACKEND_AUTHORITATIVE_FIELD_REJECTED
}
