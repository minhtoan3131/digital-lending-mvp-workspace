package com.digitalbank.lending.saga.platform.persistence.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Verifies the audit JPA mapping and append-only application boundary against PostgreSQL.
 */
class SecurityAuditEventPersistenceIT extends AbstractSagaSpringBootIT {

    private static final UUID EVENT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID SECOND_EVENT_ID =
            UUID.fromString("11111111-1111-4111-8111-222222222222");
    private static final UUID RESOURCE_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID CORRELATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final Instant CREATED_AT =
            Instant.parse("2026-10-13T03:00:00Z");

    @Autowired
    private SecurityAuditEventStorePort storePort;

    /**
     * Verifies that one append stores every canonical field exactly once.
     */
    @Test
    void append_ShouldPersistExactEvent_WhenEventIsValid() {
        storePort.append(event(EVENT_ID));

        StoredAuditEvent stored = load(EVENT_ID);

        assertThat(stored.eventType())
                .isEqualTo("RESOURCE_OWNERSHIP_VIOLATION");
        assertThat(stored.principalType()).isEqualTo("CUSTOMER");
        assertThat(stored.principalId()).isEqualTo("customer-user-001");
        assertThat(stored.action()).isEqualTo("READ_APPLICATION");
        assertThat(stored.resourceType()).isEqualTo("LOAN_APPLICATION");
        assertThat(stored.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(stored.outcome()).isEqualTo("REJECTED");
        assertThat(stored.reasonCode()).isEqualTo("OWNERSHIP_MISMATCH");
        assertThat(stored.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(stored.evidenceReference()).isNull();
        assertThat(stored.payload()).isEqualTo("{}");
        assertThat(stored.createdAt()).isEqualTo(CREATED_AT);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(rowCount).isEqualTo(1);
    }

    /**
     * Verifies that separate append calls create separate immutable facts.
     */
    @Test
    void append_ShouldCreateTwoRows_WhenEventIdsAreDifferent() {
        storePort.append(event(EVENT_ID));
        storePort.append(event(SECOND_EVENT_ID));

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(rowCount).isEqualTo(2);
    }

    /**
     * Verifies that a duplicate event identity is not silently converted into an update.
     */
    @Test
    void append_ShouldRejectDuplicateId_WhenEventAlreadyExists() {
        storePort.append(event(EVENT_ID));

        assertThatThrownBy(() -> storePort.append(event(EVENT_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(rowCount).isEqualTo(1);
    }

    private StoredAuditEvent load(UUID eventId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT event_type,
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
                WHERE security_audit_event_id = ?
                """,
                (resultSet, rowNumber) -> new StoredAuditEvent(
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
                        resultSet.getObject("created_at", OffsetDateTime.class).toInstant()),
                eventId);
    }

    private static SecurityAuditEvent event(UUID eventId) {
        return new SecurityAuditEvent(
                eventId,
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                "customer-user-001",
                SecurityAuditAction.READ_APPLICATION,
                SecurityAuditResourceType.LOAN_APPLICATION,
                RESOURCE_ID,
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                CORRELATION_ID,
                null,
                Map.of(),
                CREATED_AT);
    }

    /**
     * Read-only projection used only to assert the physical database mapping.
     */
    private record StoredAuditEvent(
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
