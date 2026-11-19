package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Public response of an accepted disbursement confirmation. A replay has the same {@code data}
 * as the first answer.
 */
public record ConfirmDisbursementResponse(Data data, Meta meta) {

    static ConfirmDisbursementResponse from(ConfirmDisbursementResult result, String correlationId) {
        return new ConfirmDisbursementResponse(
                new Data(
                        result.loanApplicationId(),
                        result.disbursementTransactionId(),
                        result.applicationStatus().name(),
                        result.acceptedAt()),
                new Meta(correlationId, result.idempotencyReplayed()));
    }

    public record Data(
            UUID loanApplicationId,
            UUID disbursementTransactionId,
            String applicationStatus,
            Instant acceptedAt) {
    }

    /** {@code idempotencyReplayed} is {@code true} when Saga returned the first saved answer. */
    public record Meta(String correlationId, boolean idempotencyReplayed) {
    }
}
