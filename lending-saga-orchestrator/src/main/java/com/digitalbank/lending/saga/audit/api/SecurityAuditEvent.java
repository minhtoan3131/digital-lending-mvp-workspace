package com.digitalbank.lending.saga.audit.api;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One immutable, sanitized security event.
 *
 * <p>It holds only canonical IDs and allowed values, never tokens, OTP values, raw request bodies,
 * CIF values, provider responses or stack traces. Resource type and resource ID are both present or
 * both absent. The payload is copied so a caller cannot change it later.</p>
 */
public record SecurityAuditEvent(
        UUID securityAuditEventId,
        SecurityAuditEventType eventType,
        SecurityAuditPrincipalType principalType,
        String principalId,
        SecurityAuditAction action,
        SecurityAuditResourceType resourceType,
        UUID resourceId,
        SecurityAuditOutcome outcome,
        SecurityAuditReasonCode reasonCode,
        UUID correlationId,
        String evidenceReference,
        Map<String, String> payload,
        Instant createdAt) {

    public SecurityAuditEvent {
        requireNonNull(securityAuditEventId, "securityAuditEventId");
        requireNonNull(eventType, "eventType");
        requireNonNull(principalType, "principalType");
        principalId = requireText(principalId, "principalId", 128);
        requireNonNull(action, "action");
        requireResourcePair(resourceType, resourceId);
        requireNonNull(outcome, "outcome");
        requireNonNull(reasonCode, "reasonCode");
        requireUuidV4(correlationId, "correlationId");

        if (evidenceReference != null) {
            evidenceReference = requireText(
                    evidenceReference,
                    "evidenceReference",
                    128);
        }

        payload = immutablePayload(payload);
        requireNonNull(createdAt, "createdAt");
    }

    /**
     * Shows only the event ID, type, action, reason code and outcome.
     */
    @Override
    public String toString() {
        return "SecurityAuditEvent[securityAuditEventId=" + securityAuditEventId
                + ", eventType=" + eventType
                + ", action=" + action
                + ", reasonCode=" + reasonCode
                + ", outcome=" + outcome + "]";
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        if (!value.equals(value.strip())) {
            throw new IllegalArgumentException(field + " must be trimmed");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(
                    field + " must not be longer than " + maxLength + " characters");
        }
        return value;
    }

    private static void requireResourcePair(
            SecurityAuditResourceType resourceType,
            UUID resourceId) {
        if ((resourceType == null) != (resourceId == null)) {
            throw new IllegalArgumentException(
                    "resourceType and resourceId must both be present or absent");
        }
    }

    private static void requireUuidV4(UUID value, String field) {
        if (value == null || value.version() != 4 || value.variant() != 2) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
    }

    private static Map<String, String> immutablePayload(Map<String, String> value) {
        if (value == null) {
            throw new IllegalArgumentException("payload must not be null");
        }
        try {
            return Map.copyOf(value);
        } catch (NullPointerException exception) {
            throw new IllegalArgumentException(
                    "payload keys and values must not be null",
                    exception);
        }
    }

    private static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
        return value;
    }
}
