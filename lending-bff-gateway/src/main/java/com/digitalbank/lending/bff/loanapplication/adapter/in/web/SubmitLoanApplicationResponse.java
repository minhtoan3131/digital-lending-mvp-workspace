package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Defines the public response for a submitted loan application.
 *
 * <p>The response is built from the BFF application result. It does not expose
 * Saga wire fields, customer identity, request hashes, snapshots, persistence
 * versions, or internal idempotency records.</p>
 *
 * <p>A complete JSON response has the following structure:</p>
 *
 * <pre>{@code
 * {
 *   "data": {
 *     "loanApplicationId": "dc922f8f-e9b8-46e9-99a8-b632058a1c18",
 *     "applicationStatus": "PENDING_EVALUATION",
 *     "submittedAt": "2026-07-29T10:15:30Z"
 *   },
 *   "meta": {
 *     "correlationId": "11111111-1111-4111-8111-111111111111",
 *     "idempotencyReplayed": false
 *   }
 * }
 * }</pre>
 *
 * @param data stable public application acceptance
 * @param meta request tracing and replay metadata
 */
public record SubmitLoanApplicationResponse(Data data, Meta meta) {

    static SubmitLoanApplicationResponse from(
            SubmitLoanApplicationResult result, String correlationId) {
        return new SubmitLoanApplicationResponse(
                new Data(
                        result.loanApplicationId(),
                        result.applicationStatus().name(),
                        result.submittedAt()),
                new Meta(correlationId, result.idempotencyReplayed()));
    }

    /**
     * Holds stable application acceptance data.
     *
     * @param loanApplicationId identifier created by Saga
     * @param applicationStatus initial application status
     * @param submittedAt original submission time
     */
    public record Data(UUID loanApplicationId, String applicationStatus, Instant submittedAt) {
    }

    /**
     * Holds request metadata returned to the Client.
     *
     * @param correlationId canonical correlation ID for the current request
     * @param idempotencyReplayed whether this response came from durable replay
     */
    public record Meta(String correlationId, boolean idempotencyReplayed) {
    }
}

