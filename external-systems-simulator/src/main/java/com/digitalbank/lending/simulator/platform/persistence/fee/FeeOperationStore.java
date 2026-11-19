package com.digitalbank.lending.simulator.platform.persistence.fee;

import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reads and writes fee collection results through JPA.
 */
@Component
public class FeeOperationStore {

    private final FeeOperationJpaRepository repository;

    public FeeOperationStore(FeeOperationJpaRepository repository) {
        this.repository = repository;
    }

    public Optional<FeeOperationOutcome> findByFeeOperationId(UUID feeOperationId) {
        return repository.findById(feeOperationId)
                .map(FeeOperationEntity::toOutcome);
    }

    /**
     * Saves the result only when the fee operation ID is new. Returns false when a result
     * already exists, and then it leaves that result as it is. Call it inside a transaction.
     */
    public boolean insertIfAbsent(FeeOperationOutcome outcome) {
        int inserted = repository.insertIfAbsent(
                outcome.feeOperationId(),
                outcome.applicationReference(),
                outcome.outcome().name(),
                outcome.transactionReference(),
                outcome.feeAmount(),
                outcome.currency(),
                outcome.recordedAt()
        );
        return inserted == 1;
    }
}
