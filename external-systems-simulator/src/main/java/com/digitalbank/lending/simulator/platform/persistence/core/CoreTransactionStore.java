package com.digitalbank.lending.simulator.platform.persistence.core;

import com.digitalbank.lending.simulator.core.CoreTransaction;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reads and writes core transactions through JPA.
 */
@Component
public class CoreTransactionStore {

    private final CoreTransactionJpaRepository repository;

    public CoreTransactionStore(CoreTransactionJpaRepository repository) {
        this.repository = repository;
    }

    public Optional<CoreTransaction> findByClientTransactionRef(UUID clientTransactionRef) {
        return repository.findById(clientTransactionRef)
                .map(CoreTransactionEntity::toTransaction);
    }

    /**
     * Saves the transaction only when the client transaction reference is new. Returns false
     * when a transaction already exists, and then it leaves that transaction as it is. Call it
     * inside a transaction.
     */
    public boolean insertIfAbsent(CoreTransaction transaction) {
        int inserted = repository.insertIfAbsent(
                transaction.clientTransactionRef(),
                transaction.hostTransactionId(),
                transaction.status().name(),
                transaction.transactionAmount(),
                transaction.currencyCode(),
                transaction.bookedAt(),
                transaction.rejectionCode(),
                transaction.rejectedAt());
        return inserted == 1;
    }
}
