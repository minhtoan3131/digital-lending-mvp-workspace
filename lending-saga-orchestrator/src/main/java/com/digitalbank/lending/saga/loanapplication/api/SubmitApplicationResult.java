package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Returns stable acceptance data and the decision made for this request.
 *
 * @param acceptance original stable acceptance
 * @param replayed {@code true} when the result came from a durable snapshot
 */
public record SubmitApplicationResult(SubmitApplicationAcceptance acceptance, boolean replayed) {

    public SubmitApplicationResult {
        if (acceptance == null) {
            throw new IllegalArgumentException("acceptance must not be null");
        }
    }
}

