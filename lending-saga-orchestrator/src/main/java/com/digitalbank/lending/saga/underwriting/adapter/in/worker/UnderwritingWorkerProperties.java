package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds bounded worker scheduling, lease, and claim-attempt settings.
 *
 * @param enabled whether scheduled polling is enabled
 * @param workerId stable identity of this worker instance
 * @param pollingInterval delay between completed polling runs
 * @param batchSize maximum work items processed by one polling run
 * @param leaseDuration ownership duration for one claimed step
 * @param leaseSafetyMargin time reserved for the guarded database transition
 * @param maxAttempts maximum consecutive claims allowed for one step
 */
@ConfigurationProperties(prefix = "digital-lending.saga.underwriting-worker")
public record UnderwritingWorkerProperties(
        boolean enabled,
        String workerId,
        Duration pollingInterval,
        int batchSize,
        Duration leaseDuration,
        Duration leaseSafetyMargin,
        int maxAttempts) {

    private static final Duration MAX_POLLING_INTERVAL = Duration.ofMinutes(1);
    private static final int MAX_BATCH_SIZE = 100;
    private static final Duration MAX_LEASE_DURATION = Duration.ofMinutes(5);
    private static final Duration MAX_LEASE_SAFETY_MARGIN = Duration.ofSeconds(30);
    private static final int MAX_ATTEMPTS = 10;

    public UnderwritingWorkerProperties {
        if (workerId == null
                || workerId.isBlank()
                || !workerId.equals(workerId.strip())
                || workerId.length() > 128) {
            throw new IllegalStateException(
                    "underwriting-worker.worker-id must be non-blank, trimmed, "
                            + "and at most 128 characters");
        }

        requirePositiveAndBounded(
                pollingInterval,
                MAX_POLLING_INTERVAL,
                "polling-interval",
                "1 minute");
        requirePositiveAndBounded(
                leaseDuration,
                MAX_LEASE_DURATION,
                "lease-duration",
                "5 minutes");
        requirePositiveAndBounded(
                leaseSafetyMargin,
                MAX_LEASE_SAFETY_MARGIN,
                "lease-safety-margin",
                "30 seconds");

        if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
            throw new IllegalStateException(
                    "underwriting-worker.batch-size must be between 1 and 100");
        }

        if (maxAttempts < 1 || maxAttempts > MAX_ATTEMPTS) {
            throw new IllegalStateException(
                    "underwriting-worker.max-attempts must be between 1 and 10");
        }
    }

    private static void requirePositiveAndBounded(
            Duration value,
            Duration maximum,
            String property,
            String maximumText) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "underwriting-worker." + property + " must be positive");
        }
        if (value.compareTo(maximum) > 0) {
            throw new IllegalStateException(
                    "underwriting-worker." + property + " must not exceed " + maximumText);
        }
    }
}

