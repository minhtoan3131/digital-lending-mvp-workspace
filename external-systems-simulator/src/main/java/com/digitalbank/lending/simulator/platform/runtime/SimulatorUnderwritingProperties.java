package com.digitalbank.lending.simulator.platform.runtime;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Runtime settings for underwriting provider simulations.
 *
 * @param grpcPort Rule Engine gRPC listen port; zero requests a random test port
 * @param cicTimeoutDelay delay applied only when CIC_TIMEOUT is active
 */
@ConfigurationProperties(prefix = "digital-lending.simulator.underwriting")
public record SimulatorUnderwritingProperties(
        int grpcPort,
        Duration cicTimeoutDelay) {

    public SimulatorUnderwritingProperties {
        if (grpcPort < 0 || grpcPort > 65_535) {
            throw new IllegalArgumentException("grpcPort must be between 0 and 65535");
        }
        if (cicTimeoutDelay == null
                || cicTimeoutDelay.isZero()
                || cicTimeoutDelay.isNegative()) {
            throw new IllegalArgumentException("cicTimeoutDelay must be positive");
        }
    }
}

