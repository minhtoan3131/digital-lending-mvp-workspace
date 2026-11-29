package com.digitalbank.lending.saga.disbursement.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The fixed wait between two core status checks.
 */
public record CoreStatusPollInterval(Duration value) {

    public CoreStatusPollInterval {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("value must be positive");
        }
    }

    public Instant nextAttemptAt(Instant now) {
        return now.plus(value);
    }
}
