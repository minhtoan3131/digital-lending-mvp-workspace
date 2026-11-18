package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;

/**
 * One document reference linked to a loan application.
 *
 * <p>It holds only the opaque DMS reference and its declared type. It does not prove that the
 * document exists or belongs to the customer.</p>
 */
public record LoanDocumentReferenceData(
        String documentId,
        LoanDocumentType documentType,
        Instant createdAt
) {

    public LoanDocumentReferenceData {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalArgumentException("documentId must not be blank");
        }
        if (documentId.length() > 64) {
            throw new IllegalArgumentException(
                    "documentId must not be longer than 64 characters"
            );
        }
        if (!documentId.equals(documentId.strip())) {
            throw new IllegalArgumentException("documentId must be trimmed");
        }
        if (documentType == null) {
            throw new IllegalArgumentException("documentType must not be null");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("createdAt must not be null");
        }
    }
}
