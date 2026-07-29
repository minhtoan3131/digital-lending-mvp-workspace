package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Carries one document reference in a submit application command.
 *
 * <p>The document ID is an opaque DMS reference. This record validates only
 * its shape and declared type. It does not call DMS or prove ownership.</p>
 *
 * @param documentId trimmed opaque document reference
 * @param documentType declared document type
 */
public record SubmitDocumentCommand(String documentId, LoanDocumentType documentType) {

    public SubmitDocumentCommand {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalArgumentException("documentId must not be blank");
        }
        if (!documentId.equals(documentId.strip())) {
            throw new IllegalArgumentException("documentId must be trimmed");
        }
        if (documentId.length() > 64) {
            throw new IllegalArgumentException("documentId must not be longer than 64 characters");
        }
        if (documentType == null) {
            throw new IllegalArgumentException("documentType must not be null");
        }
    }
}

