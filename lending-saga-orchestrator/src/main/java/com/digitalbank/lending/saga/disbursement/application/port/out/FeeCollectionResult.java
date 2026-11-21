package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

/**
 * The result of one fee collection call. It has exactly three forms.
 *
 * <p>Only {@link Declined} is a final refusal. Every other problem is {@link Retryable}.</p>
 */
public sealed interface FeeCollectionResult {

    /** The fee was collected now, or an earlier call already collected it. */
    record Collected(String feeTransactionRef) implements FeeCollectionResult {

        public Collected {
            DisbursementTransaction.requireFeeTransactionRef(feeTransactionRef);
        }
    }

    /** The fee system refused the fee for good. */
    record Declined() implements FeeCollectionResult {
    }

    /** The result is unknown or temporary. The same fee operation may be sent again. */
    record Retryable(FeeCollectionRetryReason reason) implements FeeCollectionResult {

        public Retryable {
            if (reason == null) {
                throw new IllegalArgumentException("reason must not be null");
            }
        }
    }
}
