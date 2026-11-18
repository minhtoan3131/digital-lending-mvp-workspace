package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Public response of a submitted loan application. It hides Saga wire fields, customer identity,
 * request
 * hashes, snapshots, persistence versions and idempotency records.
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

    public record Data(UUID loanApplicationId, String applicationStatus, Instant submittedAt) {
    }

    /**
     * {@code idempotencyReplayed} is {@code true} when Saga replayed a completed request.
     */
    public record Meta(String correlationId, boolean idempotencyReplayed) {
    }
}

