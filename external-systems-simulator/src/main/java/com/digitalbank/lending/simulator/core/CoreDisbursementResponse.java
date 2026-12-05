package com.digitalbank.lending.simulator.core;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * The response body of the core transfer endpoint. It is always built from the stored
 * transaction.
 */
public record CoreDisbursementResponse(
        UUID clientTransactionRef,
        @JsonInclude(JsonInclude.Include.NON_NULL) String hostTransactionId,
        CoreTransaction.Status transactionStatus,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant bookedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String rejectionCode,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant rejectedAt) {

    static CoreDisbursementResponse from(CoreTransaction transaction) {
        return new CoreDisbursementResponse(
                transaction.clientTransactionRef(),
                transaction.hostTransactionId(),
                transaction.status(),
                transaction.bookedAt(),
                transaction.rejectionCode(),
                transaction.rejectedAt());
    }
}
