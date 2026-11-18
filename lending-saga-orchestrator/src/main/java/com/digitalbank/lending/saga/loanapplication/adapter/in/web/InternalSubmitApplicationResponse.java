package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import java.time.Instant;
import java.util.UUID;

/**
 * The internal acceptance returned to the BFF.
 *
 * <p>It has only stable acceptance fields and the replay decision. It has no customer data, request
 * hash, version, snapshot JSON or internal record IDs.</p>
 */
public record InternalSubmitApplicationResponse(
        UUID loanApplicationId,
        String applicationStatus,
        Instant submittedAt,
        boolean idempotencyReplayed
) {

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

