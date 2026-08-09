package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Exception thrown when a background worker tries to update an underwriting execution,
 * but its claim or lease is no longer current.
 *
 * <p>This usually happens when a worker takes too long to process a step,
 * and another worker reclaims the execution after the lease expires.</p>
 */
public final class StaleUnderwritingExecutionException extends RuntimeException {

    public StaleUnderwritingExecutionException() {
        super("The underwriting execution claim is no longer current");
    }
}