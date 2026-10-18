package com.digitalbank.lending.saga.audit.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verifies required audit commit semantics through Spring and PostgreSQL.
 *
 * <p>The test methods are intentionally not transactional. A JDBC read after
 * the use case returns therefore observes only committed data.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class SecurityAuditTransactionIT extends AbstractSagaSpringBootIT {

    private static final UUID RESOURCE_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String PRINCIPAL_ID = "customer-user-001";

    @Autowired
    private RecordSecurityAuditEventUseCase useCase;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void record_ShouldCommitExactEventBeforeReturning_WhenCommandIsValid(
            CapturedOutput output) {
        useCase.record(command());

        StoredAuditEvent stored = loadByCorrelationId(CORRELATION_ID);

        assertThat(stored.securityAuditEventId().version()).isEqualTo(4);
        assertThat(stored.eventType())
                .isEqualTo("RESOURCE_OWNERSHIP_VIOLATION");
        assertThat(stored.principalType()).isEqualTo("CUSTOMER");
        assertThat(stored.principalId()).isEqualTo(PRINCIPAL_ID);
        assertThat(stored.action()).isEqualTo("READ_APPLICATION");
        assertThat(stored.resourceType()).isEqualTo("LOAN_APPLICATION");
        assertThat(stored.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(stored.outcome()).isEqualTo("REJECTED");
        assertThat(stored.reasonCode()).isEqualTo("OWNERSHIP_MISMATCH");
        assertThat(stored.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(stored.evidenceReference()).isNull();
        assertThat(stored.payload()).isEqualTo("{}");
        assertThat(stored.createdAt()).isNotNull();

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(count).isEqualTo(1);

        assertThat(output.getAll())
                .contains("operation=SECURITY_AUDIT outcome=RECORDED")
                .contains("eventType=RESOURCE_OWNERSHIP_VIOLATION")
                .contains("correlationId=" + CORRELATION_ID);
        assertNoSensitiveText(output.getAll());
    }

    @Test
    void record_ShouldRejectCallerWithoutAppend_WhenOuterTransactionIsActive() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outer.executeWithoutResult(
                status -> useCase.record(command())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(
                        "Security audit recording must start outside a transaction");

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(count).isZero();
    }

    private StoredAuditEvent loadByCorrelationId(UUID correlationId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT security_audit_event_id,
                       event_type,
                       principal_type,
                       principal_id,
                       action,
                       resource_type,
                       resource_id,
                       outcome,
                       reason_code,
                       correlation_id,
                       evidence_reference,
                       payload::text AS payload,
                       created_at
                FROM security_audit_event
                WHERE correlation_id = ?
                """,
                (resultSet, rowNumber) -> new StoredAuditEvent(
                        resultSet.getObject(
                                "security_audit_event_id",
                                UUID.class),
                        resultSet.getString("event_type"),
                        resultSet.getString("principal_type"),
                        resultSet.getString("principal_id"),
                        resultSet.getString("action"),
                        resultSet.getString("resource_type"),
                        resultSet.getObject("resource_id", UUID.class),
                        resultSet.getString("outcome"),
                        resultSet.getString("reason_code"),
                        resultSet.getObject("correlation_id", UUID.class),
                        resultSet.getString("evidence_reference"),
                        resultSet.getString("payload"),
                        resultSet.getObject(
                                "created_at",
                                OffsetDateTime.class).toInstant()),
                correlationId);
    }

    /**
     * Fails with a safe description instead of printing the private fixtures.
     */
    private static void assertNoSensitiveText(String text) {
        boolean found = List.of(PRINCIPAL_ID, RESOURCE_ID.toString())
                .stream()
                .anyMatch(text::contains);
        assertThat(found)
                .as("Sensitive audit data must not appear in logs")
                .isFalse();
    }

    private static RecordSecurityAuditEventCommand command() {
        return new RecordSecurityAuditEventCommand(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                PRINCIPAL_ID,
                SecurityAuditAction.READ_APPLICATION,
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                CORRELATION_ID);
    }

    /**
     * Read-only projection used to assert the committed database row.
     */
    private record StoredAuditEvent(
            UUID securityAuditEventId,
            String eventType,
            String principalType,
            String principalId,
            String action,
            String resourceType,
            UUID resourceId,
            String outcome,
            String reasonCode,
            UUID correlationId,
            String evidenceReference,
            String payload,
            Instant createdAt) {
    }
}
