package com.digitalbank.lending.simulator.platform.persistence.journal;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity of table {@code simulator_call_journal}. It stores safe metadata only: no raw
 * bodies, headers, JWTs, secrets, passwords, document binary or raw PII.
 */
@Entity
@Table(name = "simulator_call_journal")
class SimulatorCallJournalEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "call_name", nullable = false, length = 64)
    private String callName;

    @Column(name = "correlation_id")
    private UUID correlationId;

    @Column(name = "operation_id", length = 128)
    private String operationId;

    @Column(name = "result_status", nullable = false, length = 32)
    private String resultStatus;

    @Column(name = "detail", length = 256)
    private String detail;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected SimulatorCallJournalEntity() {
        // Required by JPA.
    }

    private SimulatorCallJournalEntity(
            UUID id,
            String callName,
            UUID correlationId,
            String operationId,
            String resultStatus,
            String detail,
            Instant recordedAt
    ) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (callName == null || callName.isBlank()) {
            throw new IllegalArgumentException("callName must not be blank");
        }
        if (callName.length() > 64) {
            throw new IllegalArgumentException("callName must not be longer than 64 characters");
        }
        if (operationId != null && operationId.length() > 128) {
            throw new IllegalArgumentException("operationId must not be longer than 128 characters");
        }
        if (resultStatus == null || resultStatus.isBlank()) {
            throw new IllegalArgumentException("resultStatus must not be blank");
        }
        if (resultStatus.length() > 32) {
            throw new IllegalArgumentException("resultStatus must not be longer than 32 characters");
        }
        if (detail != null && detail.length() > 256) {
            throw new IllegalArgumentException("detail must not be longer than 256 characters");
        }
        if (recordedAt == null) {
            throw new IllegalArgumentException("recordedAt must not be null");
        }

        this.id = id;
        this.callName = callName;
        this.correlationId = correlationId;
        this.operationId = operationId;
        this.resultStatus = resultStatus;
        this.detail = detail;
        this.recordedAt = recordedAt;
    }

    /**
     * The caller must pass an already sanitized detail, so raw detail is never saved by
     * mistake.
     */
    static SimulatorCallJournalEntity create(
            UUID id,
            SimulatorCallJournalWriteCommand command,
            String sanitizedDetail,
            Instant recordedAt
    ) {
        return new SimulatorCallJournalEntity(
                id,
                command.callName(),
                command.correlationId(),
                command.operationId(),
                command.resultStatus(),
                sanitizedDetail,
                recordedAt
        );
    }

    SimulatorCallJournalEntry toEntry() {
        return new SimulatorCallJournalEntry(
                id,
                callName,
                correlationId,
                operationId,
                resultStatus,
                detail,
                recordedAt
        );
    }
}