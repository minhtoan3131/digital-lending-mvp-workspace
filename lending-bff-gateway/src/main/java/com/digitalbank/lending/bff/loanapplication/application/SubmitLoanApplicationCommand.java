package com.digitalbank.lending.bff.loanapplication.application;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Carries a normalized loan application submission through the BFF.
 *
 * <p>The command contains verified customer context, a canonical idempotency
 * key, and normalized business input. It does not contain a raw JWT or any
 * HTTP-specific type.</p>
 *
 * @param requestContext verified customer and correlation context
 * @param idempotencyKey canonical UUID v4 supplied by the Client
 * @param productCode supported loan product code
 * @param requestedAmount requested amount in VND
 * @param termMonths requested term in months
 * @param loanPurpose normalized customer purpose
 * @param settlementAccountId normalized settlement account reference
 * @param documents normalized document references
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
     * Describes one normalized document reference in the submit command.
     *
     * @param documentId opaque document reference returned by document upload
     * @param documentType supported document type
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

