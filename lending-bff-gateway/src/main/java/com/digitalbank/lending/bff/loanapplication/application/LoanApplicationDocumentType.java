package com.digitalbank.lending.bff.loanapplication.application;

/**
 * Lists document types accepted when a customer submits a loan application.
 *
 * <p>The enum belongs to the BFF application model. It must not depend on the
 * public request DTO or the Saga internal wire DTO.</p>
 */
public enum LoanApplicationDocumentType {
    IDENTITY_DOCUMENT,
    INCOME_PROOF,
    OTHER_SUPPORTING_DOCUMENT
}

