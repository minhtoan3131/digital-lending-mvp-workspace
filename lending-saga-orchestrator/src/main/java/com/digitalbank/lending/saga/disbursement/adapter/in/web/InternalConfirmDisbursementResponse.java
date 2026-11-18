package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import java.time.Instant;
import java.util.UUID;

/**
 * The {@code 202} body returned to the BFF. {@code data} is the saved acceptance. A replay returns
 * the same {@code data} as the first answer.
 */
record InternalConfirmDisbursementResponse(Data data, Meta meta) {

    record Data(
            UUID loanApplicationId,
            UUID disbursementTransactionId,
            String applicationStatus,
            Instant acceptedAt) {
    }

    record Meta(UUID correlationId, boolean idempotencyReplayed) {
    }

    /**
     * @param correlationId the correlation ID of this request, not the one saved on the first call
     */
    static InternalConfirmDisbursementResponse from(
            ConfirmDisbursementResult result,
            UUID correlationId) {
        DisbursementAcceptance acceptance = result.acceptance();
        return new InternalConfirmDisbursementResponse(
                new Data(
                        acceptance.loanApplicationId(),
                        acceptance.disbursementTransactionId(),
                        acceptance.applicationStatus().name(),
                        acceptance.acceptedAt()),
                new Meta(correlationId, result.replayed()));
    }
}
