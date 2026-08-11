package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

/**
 * Indicates that an underwriting provider request violates its wire contract.
 *
 * <p>The exception contains only a safe public message. Raw request data,
 * customer references, tokens, and internal exception details must not be
 * added to this exception.</p>
 */
public final class UnderwritingProviderRequestException extends RuntimeException {

    private UnderwritingProviderRequestException(String message) {
        super(message);
    }

    public static UnderwritingProviderRequestException invalidRequest() {
        return new UnderwritingProviderRequestException("The request is invalid");
    }
}

