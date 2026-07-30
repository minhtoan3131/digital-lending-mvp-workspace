package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Defines the strict public JSON body for loan application submission.
 *
 * <p>The body contains only customer-provided business data. Customer
 * identity, application status, timestamps, idempotency decisions, and
 * backend identifiers must not be accepted from the Client.</p>
 */
public record SubmitLoanApplicationRequest(
        @NotBlank
        @Pattern(regexp = "CONSUMER_CASH_LOAN_V1")
        String productCode,

        @NotNull
        @Min(10_000_000L)
        @Max(100_000_000L)
        Long requestedAmount,

        @NotNull
        @Min(1)
        Integer termMonths,

        @NotBlank
        String loanPurpose,

        @NotBlank
        String settlementAccountId,

        @NotNull
        @Size(min = 1, max = 5)
        List<@NotNull @Valid DocumentReference> documents) {

    /**
     * Defines one document reference supplied in the public request.
     *
     * <p>The document ID is treated as an opaque reference. Submission does
     * not call DMS to verify existence or ownership.</p>
     */
    public record DocumentReference(
            @NotBlank
            String documentId,

            @NotNull
            DocumentType documentType) {
    }

    /**
     * Lists document types accepted by the public submit contract.
     */
    public enum DocumentType {
        IDENTITY_DOCUMENT,
        INCOME_PROOF,
        OTHER_SUPPORTING_DOCUMENT
    }
}

