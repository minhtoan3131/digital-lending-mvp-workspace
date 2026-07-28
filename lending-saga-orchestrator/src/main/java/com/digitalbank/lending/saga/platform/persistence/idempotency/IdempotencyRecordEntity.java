package com.digitalbank.lending.saga.platform.persistence.idempotency;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * JPA representation of one durable logical idempotency request.
 *
 * <p>The logical identity, request hash, and fingerprint version never change
 * after insertion. Only controlled processing-state transitions may add a
 * resource reference and replay snapshot.</p>
 *
 * <p>{@code responseSnapshot} is mapped as PostgreSQL JSONB. It stores a
 * client-safe replay result, not a JPA entity or the original request.</p>
 */
@Entity
@Table(name = "idempotency_record")
class IdempotencyRecordEntity extends BaseJpaEntity {

    @Column(name = "principal_id", nullable = false, length = 128, updatable = false)
    private String principalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, length = 40, updatable = false)
    private IdempotencyOperationType operationType;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "fingerprint_version", nullable = false, updatable = false)
    private Integer fingerprintVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 16)
    private IdempotencyProcessingStatus processingStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", length = 40)
    private IdempotencyResourceType resourceType;

    @Column(name = "resource_id")
    private UUID resourceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_snapshot", columnDefinition = "jsonb")
    private String responseSnapshot;

    @Column(name = "snapshot_schema_version")
    private Integer snapshotSchemaVersion;

    @Column(name = "expires_at")
    private Instant expiresAt;

    protected IdempotencyRecordEntity() {
        // Required by JPA.
    }

    private IdempotencyRecordEntity(UUID id, NewIdempotencyRecord newRecord) {
        super(id, newRecord.createdAt());
        LogicalIdempotencyKey key = newRecord.logicalKey();
        principalId = key.principalId();
        operationType = key.operationType();
        idempotencyKey = key.idempotencyKey();
        requestHash = newRecord.requestHash();
        fingerprintVersion = newRecord.fingerprintVersion();
        processingStatus = IdempotencyProcessingStatus.PROCESSING;
        expiresAt = newRecord.expiresAt();
    }

    /**
     * Creates a PROCESSING entity for a newly admitted logical request.
     *
     * @param id generated persistence ID
     * @param newRecord validated admission data
     * @return new PROCESSING entity with no stable result
     */
    static IdempotencyRecordEntity create(UUID id, NewIdempotencyRecord newRecord) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (newRecord == null) {
            throw new IllegalArgumentException("newRecord must not be null");
        }
        return new IdempotencyRecordEntity(id, newRecord);
    }

    /**
     * Records the stable resource and replay result for a successful command.
     *
     * <p>The transition is allowed only once and only from PROCESSING.
     * Optimistic locking protects concurrent updates at persistence time.</p>

     * @param completion client-safe stable result
     * @param completedAt time when processing completed
     */
    void complete(IdempotencyCompletion completion, Instant completedAt) {
        if (processingStatus != IdempotencyProcessingStatus.PROCESSING) {
            throw new IllegalStateException(
                    "Only a PROCESSING idempotency record can be completed"
            );
        }
        if (completion == null) {
            throw new IllegalArgumentException("completion must not be null");
        }
        if (completedAt == null || completedAt.isBefore(createdAt())) {
            throw new IllegalArgumentException("completedAt is invalid");
        }

        processingStatus = IdempotencyProcessingStatus.COMPLETED;
        resourceType = completion.resourceType();
        resourceId = completion.resourceId();
        responseSnapshot = completion.responseSnapshot();
        snapshotSchemaVersion = completion.snapshotSchemaVersion();
        touch(completedAt);
    }

    /**
     * Maps the entity to a persistence-independent record.
     *
     * @return durable idempotency data
     */
    IdempotencyRecordData toData() {
        return new IdempotencyRecordData(
                id(),
                new LogicalIdempotencyKey(
                        principalId,
                        operationType,
                        idempotencyKey
                ),
                requestHash,
                fingerprintVersion,
                processingStatus,
                resourceType,
                resourceId,
                responseSnapshot,
                snapshotSchemaVersion,
                expiresAt,
                version(),
                createdAt(),
                updatedAt()
        );
    }
}

