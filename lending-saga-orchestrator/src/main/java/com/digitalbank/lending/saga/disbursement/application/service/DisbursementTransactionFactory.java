package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Creates the first state of a disbursement transaction.
 *
 * <p>It makes two new IDs: one for the transaction and one for the fee
 * operation. Both are created here once and never change later.
 */
@Component
public final class DisbursementTransactionFactory {

    private final IdGenerator idGenerator;

    public DisbursementTransactionFactory(IdGenerator idGenerator) {
        this.idGenerator = idGenerator;
    }

    /**
     * Creates a new transaction in {@code INIT} state.
     *
     * @param loanApplicationId the loan application to disburse
     * @param correlationId     trace ID taken from the confirm request
     * @param now               time of acceptance, shared with the response
     */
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
