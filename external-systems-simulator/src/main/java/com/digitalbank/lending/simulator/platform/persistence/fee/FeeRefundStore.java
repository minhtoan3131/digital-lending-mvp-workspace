package com.digitalbank.lending.simulator.platform.persistence.fee;

import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.fee.FeeRefundCommand;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/** Reads refund references and inserts refunds without replacing previous results. */
@Repository
class FeeRefundStore {

    private final FeeRefundJpaRepository repository;

    FeeRefundStore(FeeRefundJpaRepository repository) {
        this.repository = repository;
    }

    Optional<String> findReference(UUID refundOperationId) {
        return repository.findReference(refundOperationId);
    }

    /**
     * Returns false if either the refund ID or the original fee ID already has a refund.
     * The transaction stays usable so the caller can look up the winning row.
     */
    boolean insertIfAbsent(FeeRefundCommand command, String reference, Instant recordedAt) {
        return repository.insertIfAbsent(command.refundOperationId(), command.feeOperationId(),
                command.applicationReference(), reference, command.amount(),
                FeeOperationOutcome.CURRENCY, recordedAt) == 1;
    }
}
