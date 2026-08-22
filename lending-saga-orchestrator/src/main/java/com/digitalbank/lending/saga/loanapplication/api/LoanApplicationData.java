package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Represents canonical loan application data at the application/persistence boundary.
 *
 * <p>This record has no JPA or HTTP annotations. W2 will create it only after
 * trusted customer context and submit input have been validated.</p>
 *
 * <p>The constructor protects stable structural and state invariants. Database
 * constraints repeat the critical rules as a final durable safety boundary.
 * Keeping both checks prevents invalid data from entering through either
 * application code or direct database access.</p>
 *
 * <p>The document list is copied so callers cannot change the application
 * after construction.</p>
 */
public record LoanApplicationData(
        UUID loanApplicationId,
        String customerSubject,
        String cifCode,
        String productCode,
        long requestedAmount,
        Long approvedAmount,
        String currency,
        int termMonths,
        String loanPurpose,
        String settlementAccountId,
        LoanApplicationStatus applicationStatus,
        boolean contractSigned,
        String contractVersion,
        Instant contractSignedAt,
        Instant submittedAt,
        long version,
        Instant createdAt,
        Instant updatedAt,
        List<LoanDocumentReferenceData> documents
) {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;
    private static final Pattern CONTRACT_VERSION_PATTERN =
            Pattern.compile("^[0-9]+\\.[0-9]+$");

    public LoanApplicationData {
        requireNonNull(loanApplicationId, "loanApplicationId");
        customerSubject = requireText(customerSubject, "customerSubject", 128);
        cifCode = requireCifCode(cifCode);

        if (!"CONSUMER_CASH_LOAN_V1".equals(productCode)) {
            throw new IllegalArgumentException(
                    "productCode must be CONSUMER_CASH_LOAN_V1"
            );
        }

        requireAmount(requestedAmount, "requestedAmount");
        if (approvedAmount != null) {
            requireAmount(approvedAmount, "approvedAmount");
        }
        if (!"VND".equals(currency)) {
            throw new IllegalArgumentException("currency must be VND");
        }
        if (!List.of(6, 12, 18, 24, 36).contains(termMonths)) {
            throw new IllegalArgumentException("termMonths is not supported");
        }

        loanPurpose = requireText(loanPurpose, "loanPurpose", 100);
        settlementAccountId = requireText(
                settlementAccountId,
                "settlementAccountId",
                64
        );
        requireNonNull(applicationStatus, "applicationStatus");
        validateApprovedAmount(applicationStatus, approvedAmount);
        validateContract(contractSigned, contractVersion, contractSignedAt);

        requireNonNull(submittedAt, "submittedAt");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (submittedAt.isBefore(createdAt) || updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException(
                    "submittedAt and updatedAt must not be before createdAt"
            );
        }

        List<LoanDocumentReferenceData> sourceDocuments =
                requireNonNull(documents, "documents");
        if (sourceDocuments.isEmpty() || sourceDocuments.size() > 5) {
            throw new IllegalArgumentException(
                    "documents must contain between 1 and 5 items"
            );
        }

        HashSet<String> documentIds = new HashSet<>();
        for (LoanDocumentReferenceData document : sourceDocuments) {
            requireNonNull(document, "document");
            if (!documentIds.add(document.documentId())) {
                throw new IllegalArgumentException("documentId must be unique");
            }
        }
        documents = List.copyOf(sourceDocuments);
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        if (!value.equals(value.strip())) {
            throw new IllegalArgumentException(field + " must be trimmed");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(
                    field + " must not be longer than " + maxLength + " characters"
            );
        }
        return value;
    }

    private static String requireCifCode(String value) {
        if (value == null || !value.matches("^[A-Z0-9]{6,32}$")) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        return value;
    }

    private static void requireAmount(long value, String field) {
        if (value < MIN_AMOUNT || value > MAX_AMOUNT) {
            throw new IllegalArgumentException(field + " is outside the allowed range");
        }
    }

    private static void validateApprovedAmount(
            LoanApplicationStatus status,
            Long approvedAmount
    ) {
        boolean amountMustBeNull = status == LoanApplicationStatus.PENDING_EVALUATION
                || status == LoanApplicationStatus.MANUAL_REVIEW
                || status == LoanApplicationStatus.REJECTED;

        if (amountMustBeNull && approvedAmount != null) {
            throw new IllegalArgumentException(
                    "approvedAmount must be null for the application status"
            );
        }
        if (!amountMustBeNull && approvedAmount == null) {
            throw new IllegalArgumentException(
                    "approvedAmount is required for the application status"
            );
        }
    }

    private static void validateContract(
            boolean contractSigned,
            String contractVersion,
            Instant contractSignedAt) {
        if (!contractSigned && (contractVersion != null || contractSignedAt != null)) {
            throw new IllegalArgumentException(
                    "Unsigned application must not have contract details"
            );
        }
        if (contractSigned) {
            String validVersion = requireText(contractVersion, "contractVersion", 16);
            if (!CONTRACT_VERSION_PATTERN.matcher(validVersion).matches()) {
                throw new IllegalArgumentException("contractVersion has an invalid format");
            }
            requireNonNull(contractSignedAt, "contractSignedAt");
        }
    }

    private static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
        return value;
    }
}
