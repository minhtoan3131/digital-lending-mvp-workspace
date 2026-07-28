package com.digitalbank.lending.saga.platform.persistence.idempotency;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for durable idempotency entities.
 *
 * <p>The derived query uses the same three fields protected by the database
 * unique constraint, so lookup and admission share one logical identity.</p>
 */
interface IdempotencyRecordJpaRepository extends JpaRepository<IdempotencyRecordEntity, UUID> {

    Optional<IdempotencyRecordEntity> findByPrincipalIdAndOperationTypeAndIdempotencyKey(
            String principalId,
            IdempotencyOperationType operationType,
            UUID idempotencyKey
    );
}

