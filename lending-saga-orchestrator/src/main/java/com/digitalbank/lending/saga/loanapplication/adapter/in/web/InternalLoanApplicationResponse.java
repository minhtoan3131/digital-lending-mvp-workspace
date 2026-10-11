package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * Defines the internal read response allowlist.
 *
 * <p>Ownership, account, document, persistence version, and underwriting
 * data are excluded. Null fields remain present so the JSON shape stays
 * stable across application states.</p>
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
record InternalLoanApplicationResponse(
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

    /**
     * Maps only allowed fields from the owned application result.
     */
    static InternalLoanApplicationResponse from(GetLoanApplicationResult result) {
        return new InternalLoanApplicationResponse(
                result.loanApplicationId(),
                result.productCode(),
                result.requestedAmount(),
                result.approvedAmount(),
                result.currency(),
                result.termMonths(),
                result.loanPurpose(),
                result.applicationStatus().name(),
                result.contractSigned(),
                result.submittedAt(),
                result.updatedAt(),
                result.disbursementTransactionId());
    }
}
