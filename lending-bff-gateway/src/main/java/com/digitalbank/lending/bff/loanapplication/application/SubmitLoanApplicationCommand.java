package com.digitalbank.lending.bff.loanapplication.application;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A normalized submission with the verified customer context, a canonical idempotency key and
 * normalized business input. It has no raw JWT and no HTTP type.
 */
public record SubmitLoanApplicationCommand(
        RequestContext requestContext,
        UUID idempotencyKey,
        String productCode,
        long requestedAmount,
        int termMonths,
        String loanPurpose,
        String settlementAccountId,
        List<DocumentReference> documents
) {

    /**
     * Protects the application boundary from incomplete commands.
     *
     * <p>Detailed public validation happens before this constructor. These
     * checks keep the command safe if another inbound adapter is added later.</p>
     */
    public SubmitLoanApplicationCommand {
        Objects.requireNonNull(requestContext, "requestContext must not be null");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        requireText(productCode, "productCode");
        requireText(loanPurpose, "loanPurpose");
        requireText(settlementAccountId, "settlementAccountId");
        documents = List.copyOf(
                Objects.requireNonNull(documents, "documents must not be null")
        );

        if (documents.isEmpty()) {
            throw new IllegalArgumentException("documents must not be empty");
        }
    }

    /**
     * {@code documentId} is an opaque reference returned by document upload.
     */
    public record DocumentReference(
            String documentId,
            LoanApplicationDocumentType documentType
    ) {
        public DocumentReference {
            requireText(documentId, "documentId");
            Objects.requireNonNull(documentType, "documentType must not be null");
        }
    }

    private static void requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
    }
}

