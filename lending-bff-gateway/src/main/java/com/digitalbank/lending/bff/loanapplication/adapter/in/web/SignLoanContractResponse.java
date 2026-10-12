package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractResult;
import java.time.Instant;
import java.util.UUID;

/**
 * Returns the confirmed signature, including its original persisted signing time.
 * Replay and a new signature have the same public response shape.
 */
public record SignLoanContractResponse(Data data, Meta meta) {

    /** Creates fresh response metadata without changing Saga business data. */
    public static SignLoanContractResponse from(
            SignLoanContractResult result,
            String correlationId,
            Instant responseTime) {
        return new SignLoanContractResponse(
                new Data(result.loanApplicationId(), result.contractVersion(),
                        result.contractSigned(), result.contractSignedAt()),
                new Meta(correlationId, responseTime));
    }

    /** Contains no OTP, owner identity, database version, or replay marker. */
    public record Data(
            UUID loanApplicationId,
            String contractVersion,
            boolean contractSigned,
            Instant contractSignedAt) {
    }

    /** Contains the current BFF response time, not the original signing time. */
    public record Meta(String correlationId, Instant timestamp) {
    }
}
