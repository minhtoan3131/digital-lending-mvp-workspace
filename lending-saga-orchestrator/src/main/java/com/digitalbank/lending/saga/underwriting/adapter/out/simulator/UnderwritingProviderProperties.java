package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds bounded network timeouts for underwriting provider calls.
 *
 * <p>The upper bound prevents an invalid configuration from holding a worker
 * for an operationally unsafe amount of time.</p>
 */
@ConfigurationProperties(prefix = "digital-lending.saga.underwriting-provider")
public record UnderwritingProviderProperties(
        Duration restConnectTimeout,
        Duration restResponseTimeout,
        Duration grpcDeadline) {

    static final Duration MAX_NETWORK_TIMEOUT = Duration.ofSeconds(30);

    public void validate() {
        requirePositiveAndBounded(restConnectTimeout, "rest-connect-timeout");
        requirePositiveAndBounded(restResponseTimeout, "rest-response-timeout");
        requirePositiveAndBounded(grpcDeadline, "grpc-deadline");
    }

    private static void requirePositiveAndBounded(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "underwriting-provider." + property + " must be positive");
        }
        if (value.compareTo(MAX_NETWORK_TIMEOUT) > 0) {
            throw new IllegalStateException(
                    "underwriting-provider." + property + " must not exceed 30 seconds");
        }
    }
}

