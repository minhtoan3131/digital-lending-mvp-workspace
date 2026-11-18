package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Document types accepted when a loan application is submitted. The caller declares the type. It
 * does not prove that the document exists or is owned by the customer.
 */
public enum LoanDocumentType {
    IDENTITY_DOCUMENT,
    INCOME_PROOF,
    OTHER_SUPPORTING_DOCUMENT
}
