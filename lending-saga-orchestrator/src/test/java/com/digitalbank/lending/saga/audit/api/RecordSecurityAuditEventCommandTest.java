package com.digitalbank.lending.saga.audit.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the trusted input boundary and command redaction contract.
 */
class RecordSecurityAuditEventCommandTest {

    private static final UUID RESOURCE_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String PRINCIPAL_ID = "customer-user-001";

    @Test
    void constructor_ShouldKeepCanonicalValues_WhenInputIsValid() {
        RecordSecurityAuditEventCommand command = command(
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID);

        assertThat(command.eventType())
                .isEqualTo(SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION);
        assertThat(command.principalType()).isEqualTo(SecurityAuditPrincipalType.CUSTOMER);
        assertThat(command.principalId()).isEqualTo(PRINCIPAL_ID);
        assertThat(command.action()).isEqualTo(SecurityAuditAction.READ_APPLICATION);
        assertThat(command.resourceType())
                .isEqualTo(SecurityAuditResourceType.LOAN_APPLICATION);
        assertThat(command.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(command.outcome()).isEqualTo(SecurityAuditOutcome.REJECTED);
        assertThat(command.reasonCode())
                .isEqualTo(SecurityAuditReasonCode.OWNERSHIP_MISMATCH);
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
    }

    @Test
    void constructor_ShouldRejectResourcePair_WhenOnlyTypeIsPresent() {
        assertThatThrownBy(() -> command(
                SecurityAuditResourceType.LOAN_APPLICATION,
                null,
                CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "resourceType and resourceId must both be present or absent");
    }

    @Test
    void constructor_ShouldRejectCorrelationId_WhenUuidIsNotVersionFour() {
        UUID versionOne =
                UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

        assertThatThrownBy(() -> command(
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                versionOne))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("correlationId must be a UUID v4");
    }

    @Test
    void toString_ShouldRedactPrincipalAndResource_WhenCommandIsPrinted() {
        String text = command(
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                CORRELATION_ID).toString();

        assertThat(text)
                .contains("eventType=RESOURCE_OWNERSHIP_VIOLATION")
                .contains("correlationId=" + CORRELATION_ID)
                .contains("sensitiveFields=REDACTED")
                .doesNotContain(PRINCIPAL_ID)
                .doesNotContain(RESOURCE_ID.toString());
    }

    private static RecordSecurityAuditEventCommand command(
            SecurityAuditResourceType resourceType,
            UUID resourceId,
            UUID correlationId) {
        return new RecordSecurityAuditEventCommand(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                PRINCIPAL_ID,
                SecurityAuditAction.READ_APPLICATION,
                resourceType,
                resourceId,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                correlationId);
    }
}
