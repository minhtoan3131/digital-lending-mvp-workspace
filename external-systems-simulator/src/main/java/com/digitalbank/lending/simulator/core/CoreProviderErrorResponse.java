package com.digitalbank.lending.simulator.core;

/**
 * The error body of the core transaction endpoints.
 */
public record CoreProviderErrorResponse(String errorCode) {

    public static CoreProviderErrorResponse invalidRequest() {
        return new CoreProviderErrorResponse("INVALID_REQUEST");
    }

    public static CoreProviderErrorResponse transactionNotFound() {
        return new CoreProviderErrorResponse("TRANSACTION_NOT_FOUND");
    }
}
