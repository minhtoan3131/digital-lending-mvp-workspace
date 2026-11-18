package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Creates the first state of a disbursement transaction.
 *
 * <p>It creates two IDs once: one for the transaction and one for the fee operation.</p>
 */
@Component
public final class DisbursementTransactionFactory {

    private final IdGenerator idGenerator;

    public DisbursementTransactionFactory(IdGenerator idGenerator) {
        this.idGenerator = idGenerator;
    }

    public DisbursementTransaction create(
            UUID loanApplicationId,
            UUID correlationId,
            Instant now) {
        UUID transactionId = idGenerator.newId();
        UUID feeOperationId = idGenerator.newId();
        return DisbursementTransaction.initial(
                transactionId,
                loanApplicationId,
                feeOperationId,
                correlationId,
                now);
    }
}
