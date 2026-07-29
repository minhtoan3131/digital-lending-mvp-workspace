package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Defines the internal acceptance returned to the BFF.
 *
 * <p>The response exposes only stable acceptance fields and the replay
 * decision for the current call. It does not expose customer data, request
 * hash, persistence version, snapshot JSON, or internal record IDs.</p>
 */
public record InternalSubmitApplicationResponse(
        UUID loanApplicationId,
        String applicationStatus,
        Instant submittedAt,
        boolean idempotencyReplayed
) {

    /**
     * Maps the application result to the internal wire response.
     *
     * @param result submit application result
     * @return safe internal acceptance
     */
    static InternalSubmitApplicationResponse from(SubmitApplicationResult result) {
        if (result == null) {
            throw new IllegalArgumentException("result must not be null");
        }

        SubmitApplicationAcceptance acceptance = result.acceptance();
        return new InternalSubmitApplicationResponse(
                acceptance.loanApplicationId(),
                acceptance.applicationStatus().name(),
                acceptance.submittedAt(),
                result.replayed()
        );
    }
}

