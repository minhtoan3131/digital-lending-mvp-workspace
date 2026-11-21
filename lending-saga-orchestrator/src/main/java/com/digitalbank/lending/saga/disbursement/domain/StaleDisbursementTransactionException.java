package com.digitalbank.lending.saga.disbursement.domain;

/**
 * A worker tried to save a result, but it no longer holds the transaction. This usually happens
 * when the lease ended and another worker took the transaction.
 */
public final class StaleDisbursementTransactionException extends RuntimeException {

    public StaleDisbursementTransactionException() {
        super("The disbursement transaction claim is no longer current");
    }
}
