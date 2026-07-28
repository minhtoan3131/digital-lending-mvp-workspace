package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Lists document types accepted by the application submission contract.
 *
 * <p>The type is declared by the caller and stored with the opaque DMS
 * reference. It does not prove that the document exists or is owned by the
 * authenticated customer.</p>
 */
public enum LoanDocumentType {
    IDENTITY_DOCUMENT,
    INCOME_PROOF,
    OTHER_SUPPORTING_DOCUMENT
}
