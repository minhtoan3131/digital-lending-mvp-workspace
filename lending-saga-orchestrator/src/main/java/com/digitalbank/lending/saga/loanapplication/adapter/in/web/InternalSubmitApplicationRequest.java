package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Defines the strict JSON body accepted from the trusted BFF.
 *
 * <p>The body contains business input only. Customer identity, idempotency
 * key, correlation ID, application status, and backend IDs must not appear
 * in this DTO.</p>
 */
public record InternalSubmitApplicationRequest(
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
        List<@NotNull @Valid DocumentReference> documents
) {

    /**
     * Defines one document reference in the internal request.
     *
     * <p>The DTO validates shape only. W3 does not call DMS to check that the
     * object exists or belongs to the customer.</p>
     */
    public record DocumentReference(
            @NotBlank
            @Size(max = 64)
            String documentId,

            @NotNull
            DocumentType documentType
    ) {
    }

    /**
     * Lists document type values allowed on the internal wire contract.
     */
    public enum DocumentType {
        IDENTITY_DOCUMENT,
        INCOME_PROOF,
        OTHER_SUPPORTING_DOCUMENT
    }
}

