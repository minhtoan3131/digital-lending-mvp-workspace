package com.digitalbank.lending.saga.disbursement.application.port.out;

public interface RefundDisbursementFeePort {

    /**
     * Requests a full refund outside a database transaction. A failed or unclear call returns
     * {@link FeeRefundResult.Retryable}. Try again with the same refund operation ID.
     */
    FeeRefundResult refund(FeeRefundRequest request);
}
