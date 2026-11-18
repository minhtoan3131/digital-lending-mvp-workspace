package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Document types for a submitted application. It is a BFF application type, so it must not depend
 * on
 * the request DTO or the Saga wire DTO.
 */
public enum LoanApplicationDocumentType {
    IDENTITY_DOCUMENT,
    INCOME_PROOF,
    OTHER_SUPPORTING_DOCUMENT
}

