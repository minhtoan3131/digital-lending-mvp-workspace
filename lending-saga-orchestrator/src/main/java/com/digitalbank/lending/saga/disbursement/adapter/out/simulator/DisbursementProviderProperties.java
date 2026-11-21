package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Network limits for fee collection calls. The upper limit stops a bad setting from holding a
 * worker for too long.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.disbursement-provider")
public record DisbursementProviderProperties(Duration grpcDeadline) {

    static final Duration MAX_GRPC_DEADLINE = Duration.ofSeconds(30);

    public DisbursementProviderProperties {
        if (grpcDeadline == null || grpcDeadline.isZero() || grpcDeadline.isNegative()) {
            throw new IllegalStateException(
                    "disbursement-provider.grpc-deadline must be positive");
        }
        if (grpcDeadline.compareTo(MAX_GRPC_DEADLINE) > 0) {
            throw new IllegalStateException(
                    "disbursement-provider.grpc-deadline must not exceed 30 seconds");
        }
    }
}
