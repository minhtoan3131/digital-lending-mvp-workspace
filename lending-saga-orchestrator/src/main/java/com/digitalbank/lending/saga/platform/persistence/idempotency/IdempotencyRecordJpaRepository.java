package com.digitalbank.lending.saga.platform.persistence.idempotency;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for idempotency entities. The derived query uses the same three fields as the unique
 * constraint.
 */
interface IdempotencyRecordJpaRepository extends JpaRepository<IdempotencyRecordEntity, UUID> {

    Optional<IdempotencyRecordEntity> findByPrincipalIdAndOperationTypeAndIdempotencyKey(
            String principalId,
            IdempotencyOperationType operationType,
            UUID idempotencyKey
    );
}

