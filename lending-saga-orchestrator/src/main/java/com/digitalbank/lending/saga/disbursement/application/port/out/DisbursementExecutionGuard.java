package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.util.UUID;

/**
 * Values that make a result save safe: the transaction ID, version, status and lease owner. A save
 * works only when the database row still has the same values.
 */
public record DisbursementExecutionGuard(
        UUID disbursementTransactionId,
        long expectedVersion,
        DisbursementExecutionStatus expectedStatus,
        String leaseOwner) {

    public DisbursementExecutionGuard {
        if (disbursementTransactionId == null) {
            throw new IllegalArgumentException("disbursementTransactionId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (expectedStatus == null) {
            throw new IllegalArgumentException("expectedStatus must not be null");
        }
        DisbursementTransaction.requireLeaseOwner(leaseOwner);
    }

    /**
     * Builds the guard from a transaction that a worker has claimed.
     */
    public static DisbursementExecutionGuard from(DisbursementTransaction transaction) {
        return new DisbursementExecutionGuard(
                transaction.disbursementTransactionId(),
                transaction.version(),
                transaction.executionStatus(),
                transaction.leaseOwner());
    }
}
