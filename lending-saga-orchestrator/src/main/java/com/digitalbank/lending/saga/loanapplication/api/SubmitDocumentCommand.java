package com.digitalbank.lending.saga.loanapplication.api;

/**
 * One document reference in a submit command. The ID is an opaque DMS reference. Only its shape is
 * checked.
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

