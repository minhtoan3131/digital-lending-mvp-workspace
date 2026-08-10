package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

/**
 * Internal adapter exception indicating an uncertain outcome during provider communication.
 * <p>
 * Encapsulates network timeouts, 5xx server errors, and malformed responses within the adapter layer,
 * allowing the Soft ACL to safely convert them into canonical uncertainty outcomes.
 */
final class SimulatorProviderUncertaintyException extends RuntimeException {

    SimulatorProviderUncertaintyException(Throwable cause) {
        super("Provider result is uncertain", cause);
    }

    SimulatorProviderUncertaintyException() {
        super("Provider result is uncertain");
    }
}

