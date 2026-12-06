package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Worker schedule and lease settings. A disbursement transaction has no attempt limit. Instead,
 * automatic work on an unclear core result or an unconfirmed fee refund stops after a deadline.
 *
 * @param leaseSafetyMargin time kept for saving the result after a provider call
 * @param coreStatusPollInterval wait before the next core status check of one transaction
 * @param operatorReviewAfter time from the creation of a transaction after which an unclear
 *     result leaves it for an operator. It must be longer than the lease and the status check
 *     interval, so a transaction always gets at least one more automatic try.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.disbursement-worker")
public record DisbursementWorkerProperties(
        boolean enabled,
        String workerId,
        Duration pollingInterval,
        int batchSize,
        Duration leaseDuration,
        Duration leaseSafetyMargin,
        Duration coreStatusPollInterval,
        Duration operatorReviewAfter) {

    private static final Duration MAX_POLLING_INTERVAL = Duration.ofMinutes(1);
    private static final int MAX_BATCH_SIZE = 100;
    private static final Duration MAX_LEASE_DURATION = Duration.ofMinutes(5);
    private static final Duration MAX_LEASE_SAFETY_MARGIN = Duration.ofSeconds(30);
    private static final Duration MAX_CORE_STATUS_POLL_INTERVAL = Duration.ofMinutes(5);
    private static final Duration MAX_OPERATOR_REVIEW_AFTER = Duration.ofDays(7);

    public DisbursementWorkerProperties {
        if (workerId == null
                || workerId.isBlank()
                || !workerId.equals(workerId.strip())
                || workerId.length() > DisbursementTransaction.LEASE_OWNER_MAX_LENGTH) {
            throw new IllegalStateException(
                    "disbursement-worker.worker-id must be non-blank, trimmed, and at most "
                            + DisbursementTransaction.LEASE_OWNER_MAX_LENGTH + " characters");
        }

        requirePositiveAndBounded(
                pollingInterval, MAX_POLLING_INTERVAL, "polling-interval", "1 minute");
        requirePositiveAndBounded(
                leaseDuration, MAX_LEASE_DURATION, "lease-duration", "5 minutes");
        requirePositiveAndBounded(
                leaseSafetyMargin, MAX_LEASE_SAFETY_MARGIN, "lease-safety-margin", "30 seconds");
        requirePositiveAndBounded(
                coreStatusPollInterval,
                MAX_CORE_STATUS_POLL_INTERVAL,
                "core-status-poll-interval",
                "5 minutes");
        requirePositiveAndBounded(
                operatorReviewAfter, MAX_OPERATOR_REVIEW_AFTER, "operator-review-after", "7 days");
        if (operatorReviewAfter.compareTo(leaseDuration) <= 0
                || operatorReviewAfter.compareTo(coreStatusPollInterval) <= 0) {
            throw new IllegalStateException("disbursement-worker.operator-review-after must be "
                    + "longer than lease-duration and core-status-poll-interval");
        }

        if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
            throw new IllegalStateException(
                    "disbursement-worker.batch-size must be between 1 and " + MAX_BATCH_SIZE);
        }
    }

    private static void requirePositiveAndBounded(
            Duration value,
            Duration maximum,
            String property,
            String maximumText) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(
                    "disbursement-worker." + property + " must be positive");
        }
        if (value.compareTo(maximum) > 0) {
            throw new IllegalStateException(
                    "disbursement-worker." + property + " must not exceed " + maximumText);
        }
    }
}
