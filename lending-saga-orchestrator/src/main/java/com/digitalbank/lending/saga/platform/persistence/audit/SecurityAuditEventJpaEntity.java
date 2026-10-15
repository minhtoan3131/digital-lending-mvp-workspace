package com.digitalbank.lending.saga.platform.persistence.audit;

import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * JPA representation of one immutable security audit event.
 *
 * <p>Every mapped column is non-updatable because the runtime contract is
 * append-only. The entity is package-private so application code cannot use
 * it as a domain or API type.</p>
 *
 * <p>This entity deliberately does not extend {@code BaseJpaEntity}. Audit
 * events have no optimistic version, update time, or state transition.</p>
 */
@Entity
@Table(name = "security_audit_event")
class SecurityAuditEventJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "security_audit_event_id", nullable = false, updatable = false)
    private UUID securityAuditEventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 64, updatable = false)
    private SecurityAuditEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "principal_type", nullable = false, length = 16, updatable = false)
    private SecurityAuditPrincipalType principalType;

    @Column(name = "principal_id", nullable = false, length = 128, updatable = false)
    private String principalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 64, updatable = false)
    private SecurityAuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", length = 64, updatable = false)
    private SecurityAuditResourceType resourceType;

    @Column(name = "resource_id", updatable = false)
    private UUID resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 16, updatable = false)
    private SecurityAuditOutcome outcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 64, updatable = false)
    private SecurityAuditReasonCode reasonCode;

    @Column(name = "correlation_id", nullable = false, updatable = false)
    private UUID correlationId;

    @Column(name = "evidence_reference", length = 128, updatable = false)
    private String evidenceReference;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "payload",
            nullable = false,
            updatable = false,
            columnDefinition = "jsonb")
    private Map<String, String> payload;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SecurityAuditEventJpaEntity() {
        // Required by JPA.
    }

    private SecurityAuditEventJpaEntity(SecurityAuditEvent event) {
        securityAuditEventId = event.securityAuditEventId();
        eventType = event.eventType();
        principalType = event.principalType();
        principalId = event.principalId();
        action = event.action();
        resourceType = event.resourceType();
        resourceId = event.resourceId();
        outcome = event.outcome();
        reasonCode = event.reasonCode();
        correlationId = event.correlationId();
        evidenceReference = event.evidenceReference();
        payload = new LinkedHashMap<>(event.payload());
        createdAt = event.createdAt();
    }

    /**
     * Maps a validated application event to a new persistence entity.
     *
     * @param event validated immutable security event
     * @return new entity that has not been persisted yet
     */
    static SecurityAuditEventJpaEntity from(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        return new SecurityAuditEventJpaEntity(event);
    }

    /**
     * Returns the assigned canonical event ID used as the JPA identity.
     *
     * @return canonical security audit event ID
     */
    @Override
    public UUID getId() {
        return securityAuditEventId;
    }

    /**
     * Marks this append-only entity as new for every repository save call.
     *
     * <p>The repository never loads and re-saves audit entities. Returning
     * {@code true} makes Spring Data use {@code EntityManager.persist} for the
     * assigned UUID instead of merging it as a possible update.</p>
     *
     * @return always {@code true} for the append-only insert path
     */
    @Override
    public boolean isNew() {
        return true;
    }
}
