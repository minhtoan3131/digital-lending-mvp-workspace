package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import java.util.UUID;

/**
 * Everything the fee system needs for one collection. All five values are required.
 *
 * <p>{@code feeOperationId} is the ID stored on the disbursement transaction. The fee system uses
 * it to collect the fee only once.</p>
 */
public record FeeCollectionRequest(
        UUID feeOperationId,
        UUID loanApplicationId,
        String debitAccountRef,
        DisbursementFee fee,
        UUID correlationId) {

    public FeeCollectionRequest {
        if (feeOperationId == null) {
            throw new IllegalArgumentException("feeOperationId must not be null");
        }
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (debitAccountRef == null || debitAccountRef.isBlank()) {
            throw new IllegalArgumentException("debitAccountRef must not be blank");
        }
        if (fee == null) {
            throw new IllegalArgumentException("fee must not be null");
        }
        if (correlationId == null) {
            throw new IllegalArgumentException("correlationId must not be null");
        }
    }
}
