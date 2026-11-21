package com.digitalbank.lending.saga.disbursement.application.port.in;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.time.Duration;
import java.time.Instant;

/**
 * A worker's request to claim one new disbursement transaction.
 */
public record ClaimDisbursementTransactionCommand(
        String leaseOwner,
        Instant claimedAt,
        Duration leaseDuration) {

    public ClaimDisbursementTransactionCommand {
        DisbursementTransaction.requireLeaseOwner(leaseOwner);
        if (claimedAt == null) {
            throw new IllegalArgumentException("claimedAt must not be null");
        }
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("leaseDuration must be positive");
        }
    }
}
