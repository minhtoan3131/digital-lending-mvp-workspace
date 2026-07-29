package com.digitalbank.lending.saga.platform.persistence.idempotency;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.idempotency.api.*;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores durable idempotency records through JPA.
 *
 * <p>The adapter performs explicit PROCESSING insertion, completion, and
 * lookup. It deliberately propagates unique-key and optimistic-lock failures
 * so the W2 use case can resolve concurrency with the correct response.</p>
 */
@Component
class JpaIdempotencyRecordStore implements IdempotencyRecordStore {

    private final IdempotencyRecordJpaRepository repository;
    private final IdGenerator idGenerator;
    private static final String LOGICAL_REQUEST_CONSTRAINT =
            "uk_idempotency_record_logical_request";

    JpaIdempotencyRecordStore(
            IdempotencyRecordJpaRepository repository,
            IdGenerator idGenerator) {
        this.repository = repository;
        this.idGenerator = idGenerator;
    }

    /**
     * Inserts and flushes one PROCESSING record.
     *
     * <p>Only the named logical-request unique constraint is translated.
     * Other integrity failures are propagated unchanged because they indicate
     * invalid state, a mapping problem, or another persistence error.</p>
     */
    @Override
    @Transactional
    public IdempotencyRecordData insertProcessing(NewIdempotencyRecord newRecord) {
        IdempotencyRecordEntity entity = IdempotencyRecordEntity.create(
                idGenerator.newId(),
                newRecord
        );

        try {
            return repository.saveAndFlush(entity).toData();
        } catch (DataIntegrityViolationException exception) {
            if (hasNamedConstraint(exception, LOGICAL_REQUEST_CONSTRAINT)) {
                throw new DuplicateLogicalIdempotencyRecordException(exception);
            }
            throw exception;
        }
    }

    /**
     * Searches the cause chain for the exact Hibernate constraint name.
     */
    private static boolean hasNamedConstraint(
            Throwable exception,
            String expectedConstraint) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation
                    && expectedConstraint.equals(violation.getConstraintName())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }





    @Override
    @Transactional
    public IdempotencyRecordData complete(
            UUID idempotencyRecordId,
            IdempotencyCompletion completion,
            Instant completedAt) {
        IdempotencyRecordEntity entity = repository
                .findById(idempotencyRecordId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Idempotency record not found"
                ));

        entity.complete(completion, completedAt);
        return repository.saveAndFlush(entity).toData();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<IdempotencyRecordData> find(LogicalIdempotencyKey logicalKey) {
        return repository
                .findByPrincipalIdAndOperationTypeAndIdempotencyKey(
                        logicalKey.principalId(),
                        logicalKey.operationType(),
                        logicalKey.idempotencyKey()
                )
                .map(IdempotencyRecordEntity::toData);
    }

    @Override
    @Transactional(readOnly = true)
    public long count() {
        return repository.count();
    }
}

