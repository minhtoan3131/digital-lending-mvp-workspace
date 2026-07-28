package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;

/**
 * Holds one document reference linked to a loan application.
 *
 * <p>The record stores only the opaque DMS reference and its declared type.
 * It does not prove that the DMS object exists or belongs to the customer.</p>
 *
 * <p>A later workflow must use an explicit
 * operation if document replacement becomes a supported business action.</p>
 *
 * @param documentId opaque DMS document reference
 * @param documentType canonical document type
 * @param createdAt time when the relation was created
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
