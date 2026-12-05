package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import java.util.UUID;

/**
 * Requests a refund of the full original fee. The refund operation ID comes from the ticket and
 * stays the same across retries. The fee operation ID identifies the original collection.
 */
public record FeeRefundRequest(
        UUID refundOperationId,
        UUID feeOperationId,
        UUID loanApplicationId,
        DisbursementFee fee,
        UUID correlationId) {

    public FeeRefundRequest {
        if (refundOperationId == null) {
            throw new IllegalArgumentException("refundOperationId must not be null");
        }
        if (feeOperationId == null) {
            throw new IllegalArgumentException("feeOperationId must not be null");
        }
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (fee == null) {
            throw new IllegalArgumentException("fee must not be null");
        }
        if (correlationId == null) {
            throw new IllegalArgumentException("correlationId must not be null");
        }
    }
}
