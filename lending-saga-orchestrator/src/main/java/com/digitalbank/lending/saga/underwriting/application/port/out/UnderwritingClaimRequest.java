package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Duration;
import java.time.Instant;

/**
 * Request to claim a task that is READY or has an expired lease. All fields are checked when
 * the record is created.
 */
public record UnderwritingClaimRequest(
        String leaseOwner,
        Instant claimedAt,
        Duration leaseDuration,
        int maxAttempts) {

    public UnderwritingClaimRequest {
        if (leaseOwner == null || leaseOwner.isBlank()) {
            throw new IllegalArgumentException("leaseOwner must not be blank");
        }
        if (claimedAt == null) {
            throw new IllegalArgumentException("claimedAt must not be null");
        }
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("leaseDuration must be positive");
        }
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts must be positive");
        }
    }
}