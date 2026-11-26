package com.digitalbank.lending.simulator.core;

import java.time.Instant;
import java.util.UUID;

/**
 * The response body of the core transfer endpoint. It is always built from the stored
 * transaction.
 */
public record CoreDisbursementResponse(
        UUID clientTransactionRef,
        String hostTransactionId,
        CoreTransaction.Status transactionStatus,
        Instant bookedAt) {

    static CoreDisbursementResponse from(CoreTransaction transaction) {
        return new CoreDisbursementResponse(
                transaction.clientTransactionRef(),
                transaction.hostTransactionId(),
                transaction.status(),
                transaction.bookedAt());
    }
}
