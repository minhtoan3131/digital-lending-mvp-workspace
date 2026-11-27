package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Network limits for fee collection (gRPC) and core transfer (REST) calls. The upper limit stops
 * a bad setting from holding a worker for too long.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.disbursement-provider")
public record DisbursementProviderProperties(
        Duration grpcDeadline,
        Duration restConnectTimeout,
        Duration restResponseTimeout) {

    static final Duration MAX_NETWORK_TIMEOUT = Duration.ofSeconds(30);

    public DisbursementProviderProperties {
        requirePositiveAndBounded(grpcDeadline, "grpc-deadline");
        requirePositiveAndBounded(restConnectTimeout, "rest-connect-timeout");
        requirePositiveAndBounded(restResponseTimeout, "rest-response-timeout");
    }

    private static void requirePositiveAndBounded(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "disbursement-provider." + property + " must be positive");
        }
        if (value.compareTo(MAX_NETWORK_TIMEOUT) > 0) {
            throw new IllegalStateException(
                    "disbursement-provider." + property + " must not exceed 30 seconds");
        }
    }
}
