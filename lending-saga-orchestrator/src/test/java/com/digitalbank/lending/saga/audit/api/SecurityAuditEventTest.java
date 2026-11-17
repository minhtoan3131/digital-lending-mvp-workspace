package com.digitalbank.lending.saga.audit.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the structural and immutability rules of the canonical audit event.
 */
class SecurityAuditEventTest {

    private static final UUID EVENT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID RESOURCE_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID CORRELATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final Instant CREATED_AT =
            Instant.parse("2026-10-13T03:00:00Z");

    /**
     * Verifies that a complete event keeps every canonical value.
     */
    @Test
    void constructor_ShouldCreateEvent_WhenAllFieldsAreValid() {
        SecurityAuditEvent event = validEvent(Map.of());

        assertThat(event.securityAuditEventId()).isEqualTo(EVENT_ID);
        assertThat(event.eventType())
                .isEqualTo(SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION);
        assertThat(event.principalType()).isEqualTo(SecurityAuditPrincipalType.CUSTOMER);
        assertThat(event.principalId()).isEqualTo("customer-user-001");
        assertThat(event.action()).isEqualTo(SecurityAuditAction.READ_APPLICATION);
        assertThat(event.resourceType())
                .isEqualTo(SecurityAuditResourceType.LOAN_APPLICATION);
        assertThat(event.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(event.outcome()).isEqualTo(SecurityAuditOutcome.REJECTED);
        assertThat(event.reasonCode()).isEqualTo(SecurityAuditReasonCode.OWNERSHIP_MISMATCH);
        assertThat(event.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(event.evidenceReference()).isNull();
        assertThat(event.payload()).isEmpty();
        assertThat(event.createdAt()).isEqualTo(CREATED_AT);
    }

    /**
     * Verifies that caller-owned payload data cannot change an existing event.
     */
    @Test
    void constructor_ShouldCopyPayload_WhenCallerChangesSourceMap() {
        Map<String, String> source = new HashMap<>();
        source.put("policy", "OWNERSHIP");

        SecurityAuditEvent event = validEvent(source);
        source.put("unsafe", "later-change");

        assertThat(event.payload())
                .containsExactly(Map.entry("policy", "OWNERSHIP"));
        assertThatThrownBy(() -> event.payload().put("another", "value"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    /**
     * Verifies that printing an event never reveals the principal, the resource, or the request
     * that produced it. These values could otherwise end up in application logs.
     */
    @Test
    void toString_ShouldHideIdentifiers_WhenEventIsPrinted() {
        String text = validEvent(Map.of("policy", "OWNERSHIP")).toString();

        assertThat(text)
                .contains(EVENT_ID.toString())
                .contains("RESOURCE_OWNERSHIP_VIOLATION")
                .contains("READ_APPLICATION")
                .contains("OWNERSHIP_MISMATCH")
                .contains("REJECTED")
                .doesNotContain("customer-user-001")
                .doesNotContain(RESOURCE_ID.toString())
                .doesNotContain(CORRELATION_ID.toString())
                .doesNotContain("policy");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", " customer-user-001", "customer-user-001 "})
    void constructor_ShouldRejectPrincipalId_WhenTextIsInvalid(String principalId) {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                principalId,
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectPrincipalId_WhenTextIsTooLong() {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "a".repeat(129),
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("principalId");
    }

    @Test
    void constructor_ShouldRejectResource_WhenOnlyTypeIsPresent() {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                null,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("resourceType and resourceId");
    }

    @Test
    void constructor_ShouldRejectResource_WhenOnlyIdIsPresent() {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                null,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("resourceType and resourceId");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " evidence-001", "evidence-001 "})
    void constructor_ShouldRejectEvidenceReference_WhenTextIsInvalid(
            String evidenceReference) {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                evidenceReference,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("evidenceReference");
    }

    @Test
    void constructor_ShouldRejectCorrelationId_WhenUuidIsNotVersionFour() {
        UUID versionOne = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                versionOne,
                null,
                Map.of(),
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("correlationId");
    }

    @Test
    void constructor_ShouldRejectPayload_WhenMapIsNull() {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                null,
                CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("payload");
    }

    @Test
    void constructor_ShouldRejectCreatedAt_WhenValueIsNull() {
        assertThatThrownBy(() -> event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                Map.of(),
                null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("createdAt");
    }

    private static SecurityAuditEvent validEvent(Map<String, String> payload) {
        return event(
                EVENT_ID,
                "customer-user-001",
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID,
                null,
                payload,
                CREATED_AT);
    }

    private static SecurityAuditEvent event(
            UUID eventId,
            String principalId,
            SecurityAuditResourceType resourceType,
            UUID resourceId,
            UUID correlationId,
            String evidenceReference,
            Map<String, String> payload,
            Instant createdAt) {
        return new SecurityAuditEvent(
                eventId,
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                principalId,
                SecurityAuditAction.READ_APPLICATION,
                resourceType,
                resourceId,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                correlationId,
                evidenceReference,
                payload,
                createdAt);
    }
}
