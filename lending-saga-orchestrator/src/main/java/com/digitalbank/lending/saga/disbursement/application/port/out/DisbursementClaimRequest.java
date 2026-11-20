package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.time.Duration;
import java.time.Instant;

/**
 * Request to claim one new disbursement transaction. The checks run when the record is created.
 */
public record DisbursementClaimRequest(
        String leaseOwner,
        Instant claimedAt,
        Duration leaseDuration) {

    public DisbursementClaimRequest {
        DisbursementTransaction.requireLeaseOwner(leaseOwner);
        if (claimedAt == null) {
            throw new IllegalArgumentException("claimedAt must not be null");
        }
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("leaseDuration must be positive");
        }
    }
}
