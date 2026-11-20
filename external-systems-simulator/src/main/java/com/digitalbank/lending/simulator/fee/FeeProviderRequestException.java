package com.digitalbank.lending.simulator.fee;

/**
 * Signals a safe fee provider request contract violation.
 */
final class FeeProviderRequestException extends RuntimeException {

    FeeProviderRequestException() {
        super("The fee collection request is invalid");
    }
}
