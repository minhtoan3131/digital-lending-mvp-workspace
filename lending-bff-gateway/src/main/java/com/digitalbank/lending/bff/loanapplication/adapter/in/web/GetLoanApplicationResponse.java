package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * Defines the public read envelope without exposing application or Saga internals.
 * Business times come from Saga; metadata time belongs to this BFF response.
 */
public record GetLoanApplicationResponse(Data data, Meta meta) {

    /** Copies the checked application view into an explicit public allowlist. */
    public static GetLoanApplicationResponse from(
            GetLoanApplicationResult result,
            String correlationId,
            Instant responseTime) {
        return new GetLoanApplicationResponse(
                new Data(result.loanApplicationId(), result.productCode(), result.requestedAmount(),
                        result.approvedAmount(), result.currency(), result.termMonths(),
                        result.loanPurpose(), result.applicationStatus().name(),
                        result.contractSigned(), result.submittedAt(), result.updatedAt(),
                        result.disbursementTransactionId()),
                new Meta(correlationId, responseTime));
    }

    /**
     * Lists all public fields. Required null values remain present in JSON.
     * Ownership, account details, OTP, and persistence version are not included.
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Data(
            UUID loanApplicationId,
            String productCode,
            long requestedAmount,
            Long approvedAmount,
            String currency,
            int termMonths,
            String loanPurpose,
            String applicationStatus,
            boolean contractSigned,
            Instant submittedAt,
            Instant updatedAt,
            UUID disbursementTransactionId) {
    }

    /** Contains trace information for this response, not business state. */
    public record Meta(String correlationId, Instant timestamp) {
    }
}
