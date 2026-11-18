package com.digitalbank.lending.saga.underwriting.domain;

/**
 * A worker tried to update an execution, but its claim or lease is no longer current. This
 * usually happens when a worker is slow and another worker reclaims the execution after the lease
 * expires.
 */
public final class StaleUnderwritingExecutionException extends RuntimeException {

    public StaleUnderwritingExecutionException() {
        super("The underwriting execution claim is no longer current");
    }
}