package com.digitalbank.lending.simulator.core;

/**
 * The error body of the core transfer endpoint.
 */
public record CoreProviderErrorResponse(String errorCode) {

    public static CoreProviderErrorResponse invalidRequest() {
        return new CoreProviderErrorResponse("INVALID_REQUEST");
    }
}
