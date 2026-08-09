package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.time.Duration;
import java.time.Instant;

/**
 * Represents a request to claim an underwriting task from the database.
 *
 * <p>A worker uses this request to lock a task that is READY or has an expired lease.
 * All fields are validated when the record is created.</p>
 *
 * @param leaseOwner    the ID or name of the worker claiming the task (cannot be blank)
 * @param claimedAt     the time when the claim is made (cannot be null)
 * @param leaseDuration how long the worker can lock the task (must be positive)
 * @param maxAttempts   the maximum number of allowed attempts to process the task (must be positive)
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