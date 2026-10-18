package com.digitalbank.lending.saga.audit.api;

import java.util.UUID;

/**
 * Carries trusted canonical values for one required security audit event.
 *
 * <p>The command must be created only after authentication and correlation
 * processing have produced trusted values. It must not contain tokens, OTP
 * values, CIF values, raw request data, exception text, or provider data.</p>
 *
 * <p>The audit service owns the event ID, creation time, evidence reference,
 * and sanitized payload. Those values are intentionally not caller input.</p>
 *
 * @param eventType stable security event category
 * @param principalType type of trusted authenticated principal
 * @param principalId trusted principal ID, already trimmed
 * @param action operation that was rejected
 * @param resourceType protected resource type, or null with no resource
 * @param resourceId protected resource ID, or null with no resource
 * @param outcome final security outcome
 * @param reasonCode stable rejection reason
 * @param correlationId canonical UUID v4 for the current request
 */
public record RecordSecurityAuditEventCommand(
        SecurityAuditEventType eventType,
        SecurityAuditPrincipalType principalType,
        String principalId,
        SecurityAuditAction action,
        SecurityAuditResourceType resourceType,
        UUID resourceId,
        SecurityAuditOutcome outcome,
        SecurityAuditReasonCode reasonCode,
        UUID correlationId) {

    public RecordSecurityAuditEventCommand {
        requireNonNull(eventType, "eventType");
        requireNonNull(principalType, "principalType");
        principalId = requireText(principalId, "principalId", 128);
        requireNonNull(action, "action");
        requireResourcePair(resourceType, resourceId);
        requireNonNull(outcome, "outcome");
        requireNonNull(reasonCode, "reasonCode");
        requireUuidV4(correlationId, "correlationId");
    }

    /**
     * Redacts principal and resource values if the command is printed by mistake.
     */
    @Override
    public String toString() {
        return "RecordSecurityAuditEventCommand[eventType=" + eventType
                + ", correlationId=" + correlationId
                + ", sensitiveFields=REDACTED]";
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

    private static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
        return value;
    }
}
