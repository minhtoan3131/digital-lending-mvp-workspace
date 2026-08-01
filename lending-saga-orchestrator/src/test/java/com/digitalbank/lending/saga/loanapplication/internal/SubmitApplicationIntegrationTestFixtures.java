package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import java.util.List;
import java.util.UUID;

/**
 * Provides stable commands for submit idempotency and transaction tests.
 *
 * <p>The values are synthetic and contain no real customer data. Each helper
 * changes only the field named by the method so a failing test clearly shows
 * which business difference produced a new fingerprint.</p>
 */
final class SubmitApplicationIntegrationTestFixtures {

    static final String CUSTOMER_A = "customer-user-001";
    static final String CUSTOMER_A_CIF = "CIF000001";
    static final String CUSTOMER_B = "customer-user-002";
    static final String CUSTOMER_B_CIF = "CIF000002";
    static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    private static final String PRODUCT_CODE = "CONSUMER_CASH_LOAN_V1";
    private static final long AMOUNT = 50_000_000L;
    private static final int TERM_MONTHS = 24;
    private static final String PURPOSE = "Chi tiêu cá nhân";
    private static final String ACCOUNT_ID = "ACC-000001";
    private static final String DOCUMENT_ID = "DMS-OBJ-7c090f3c3fea4b58";

    private SubmitApplicationIntegrationTestFixtures() {
    }

    static SubmitApplicationCommand command() {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand command(long amount) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                amount,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandForCustomer(String subject, String cifCode) {
        return create(
                subject,
                cifCode,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandWithCif(String cifCode) {
        return commandForCustomer(CUSTOMER_A, cifCode);
    }

    static SubmitApplicationCommand commandWithTerm(int termMonths) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                termMonths,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandWithPurpose(String purpose) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                purpose,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandWithAccount(String accountId) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                accountId,
                List.of(document(DOCUMENT_ID, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandWithDocumentId(String documentId) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(documentId, LoanDocumentType.INCOME_PROOF)));
    }

    static SubmitApplicationCommand commandWithDocumentType(LoanDocumentType documentType) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                List.of(document(DOCUMENT_ID, documentType)));
    }

    static SubmitApplicationCommand commandWithDocuments(
            List<SubmitDocumentCommand> documents) {
        return create(
                CUSTOMER_A,
                CUSTOMER_A_CIF,
                IDEMPOTENCY_KEY,
                AMOUNT,
                TERM_MONTHS,
                PURPOSE,
                ACCOUNT_ID,
                documents);
    }

    static SubmitDocumentCommand document(String documentId, LoanDocumentType documentType) {
        return new SubmitDocumentCommand(documentId, documentType);
    }

    static LogicalIdempotencyKey logicalKey() {
        return logicalKey(CUSTOMER_A, IdempotencyOperationType.SUBMIT_APPLICATION);
    }

    static LogicalIdempotencyKey logicalKey(
            String customerSubject,
            IdempotencyOperationType operationType) {
        return new LogicalIdempotencyKey(
                customerSubject,
                operationType,
                IDEMPOTENCY_KEY);
    }

    private static SubmitApplicationCommand create(
            String customerSubject,
            String cifCode,
            UUID idempotencyKey,
            long amount,
            int termMonths,
            String purpose,
            String accountId,
            List<SubmitDocumentCommand> documents) {
        return new SubmitApplicationCommand(
                customerSubject,
                cifCode,
                idempotencyKey,
                PRODUCT_CODE,
                amount,
                termMonths,
                purpose,
                accountId,
                documents);
    }
}

