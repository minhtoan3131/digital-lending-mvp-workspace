package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "digital-lending.saga.underwriting-worker")
public record UnderwritingWorkerProperties(
        boolean enabled,
        String workerId,
        Duration pollingInterval,
        int batchSize,
        Duration leaseDuration,
        int maxAttempts) {

    public UnderwritingWorkerProperties {
        if (workerId == null
                || workerId.isBlank()
                || !workerId.equals(workerId.strip())
                || workerId.length() > 128) {
            throw new IllegalStateException(
                    "underwriting-worker.worker-id must be non-blank, trimmed, "
                            + "and at most 128 characters");
        }

        requirePositive(pollingInterval, "polling-interval");
        requirePositive(leaseDuration, "lease-duration");

        if (batchSize <= 0) {
            throw new IllegalStateException("underwriting-worker.batch-size must be positive");
        }

        if (maxAttempts <= 0) {
            throw new IllegalStateException("underwriting-worker.max-attempts must be positive");
        }
    }

    private static void requirePositive(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "underwriting-worker." + property + " must be positive");
        }
    }

}


