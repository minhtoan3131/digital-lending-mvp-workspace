package com.digitalbank.lending.simulator.platform.runtime;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Runtime settings for the Core provider simulation.
 *
 * @param unknownOutcomeDelay wait before a transfer answer, only when CORE_UNKNOWN_OUTCOME is
 *         active; it must be longer than the caller timeout to have an effect
 */
@ConfigurationProperties(prefix = "digital-lending.simulator.core")
public record SimulatorCoreProperties(Duration unknownOutcomeDelay) {

    public SimulatorCoreProperties {
        if (unknownOutcomeDelay == null
                || unknownOutcomeDelay.isZero()
                || unknownOutcomeDelay.isNegative()) {
            throw new IllegalArgumentException("unknownOutcomeDelay must be positive");
        }
    }
}
