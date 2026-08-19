package com.digitalbank.lending.saga.underwriting.application.port.in;

import java.time.Duration;
import java.time.Instant;

/**
 * Describes one request to claim underwriting work for a worker.
 *
 * @param leaseOwner stable identifier of the worker instance
 * @param claimedAt time when the claim starts
 * @param leaseDuration maximum ownership time for the claimed step
 * @param maxAttempts maximum consecutive claims allowed for the current step
 */
public record ClaimUnderwritingExecutionCommand(
        String leaseOwner,
        Instant claimedAt,
        Duration leaseDuration,
        int maxAttempts) {

    public ClaimUnderwritingExecutionCommand {
        if (leaseOwner == null
                || leaseOwner.isBlank()
                || !leaseOwner.equals(leaseOwner.strip())
                || leaseOwner.length() > 128) {
            throw new IllegalArgumentException(
                    "leaseOwner must be non-blank, trimmed, and at most 128 characters");
        }

        if (claimedAt == null) {
            throw new IllegalArgumentException(
                    "claimedAt must not be null");
        }

        if (leaseDuration == null
                || leaseDuration.isZero()
                || leaseDuration.isNegative()) {
            throw new IllegalArgumentException(
                    "leaseDuration must be positive");
        }

        if (maxAttempts <= 0) {
            throw new IllegalArgumentException(
                    "maxAttempts must be positive");
        }
    }
}
