package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

/**
 * Only a confirmed refund allows the ticket to move out of FEE_REFUNDING.
 */
public sealed interface FeeRefundResult {

    /** The fee was refunded by this call or an earlier call with the same operation ID. */
    record Refunded(String feeRefundRef) implements FeeRefundResult {

        public Refunded {
            DisbursementTransaction.requireFeeRefundRef(feeRefundRef);
        }
    }

    /** The refund was not confirmed. Any later attempt must use the same operation ID. */
    record Retryable(FeeRefundRetryReason reason) implements FeeRefundResult {

        public Retryable {
            if (reason == null) {
                throw new IllegalArgumentException("reason must not be null");
            }
        }
    }
}
