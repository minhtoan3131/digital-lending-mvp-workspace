package com.digitalbank.lending.saga.platform.persistence.idempotency;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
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

    JpaIdempotencyRecordStore(
            IdempotencyRecordJpaRepository repository,
            IdGenerator idGenerator) {
        this.repository = repository;
        this.idGenerator = idGenerator;
    }

    @Override
    @Transactional
    public IdempotencyRecordData insertProcessing(NewIdempotencyRecord newRecord) {
        IdempotencyRecordEntity entity = IdempotencyRecordEntity.create(
                idGenerator.newId(),
                newRecord
        );
        return repository.saveAndFlush(entity).toData();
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

