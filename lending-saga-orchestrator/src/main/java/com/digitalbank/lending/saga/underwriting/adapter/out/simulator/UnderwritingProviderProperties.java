package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds network timeout settings for underwriting provider calls.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.underwriting-provider")
public record UnderwritingProviderProperties(
        Duration restConnectTimeout,
        Duration restResponseTimeout,
        Duration grpcDeadline) {

    public void validate() {
        requirePositive(restConnectTimeout, "rest-connect-timeout");
        requirePositive(restResponseTimeout, "rest-response-timeout");
        requirePositive(grpcDeadline, "grpc-deadline");
    }

    private static void requirePositive(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "underwriting-provider." + property + " must be positive");
        }
    }
}

