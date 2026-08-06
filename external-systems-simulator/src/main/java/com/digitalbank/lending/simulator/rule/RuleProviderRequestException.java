package com.digitalbank.lending.simulator.rule;

/**
 * Signals a safe Rule provider request contract violation.
 */
final class RuleProviderRequestException extends RuntimeException {

    RuleProviderRequestException() {
        super("The Rule evaluation request is invalid");
    }
}

