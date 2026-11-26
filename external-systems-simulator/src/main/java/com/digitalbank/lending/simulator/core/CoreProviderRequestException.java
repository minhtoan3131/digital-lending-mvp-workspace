package com.digitalbank.lending.simulator.core;

/**
 * Tells that a core disbursement request breaks its wire contract.
 *
 * <p>The message is safe to show. Never add account numbers, tokens or raw request data to it.</p>
 */
public final class CoreProviderRequestException extends RuntimeException {

    private CoreProviderRequestException() {
        super("The request is invalid");
    }

    public static CoreProviderRequestException invalidRequest() {
        return new CoreProviderRequestException();
    }
}
