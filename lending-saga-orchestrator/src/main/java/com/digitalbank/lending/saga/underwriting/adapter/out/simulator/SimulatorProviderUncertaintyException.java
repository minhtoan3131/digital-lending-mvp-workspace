package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

/**
 * Adapter-internal signal for an uncertain provider outcome: timeout, 5xx or malformed response.
 * The soft ACL converts it into a canonical uncertain result.
 */
final class SimulatorProviderUncertaintyException extends RuntimeException {

    SimulatorProviderUncertaintyException(Throwable cause) {
        super("Provider result is uncertain", cause);
    }

    SimulatorProviderUncertaintyException() {
        super("Provider result is uncertain");
    }
}

