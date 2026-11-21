package com.digitalbank.lending.saga.disbursement.application.port.out;

public interface CollectDisbursementFeePort {

    /**
     * Collects the fee in the fee system. It makes a network call, so the caller must not hold a
     * database transaction.
     *
     * <p>An expected problem, such as a timeout or a bad response, is returned as
     * {@link FeeCollectionResult.Retryable}. It is not thrown.</p>
     */
    FeeCollectionResult collect(FeeCollectionRequest request);
}
