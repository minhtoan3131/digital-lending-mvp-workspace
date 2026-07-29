package com.digitalbank.lending.saga.loanapplication.api;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * Carries trusted customer identity and canonical submit application input.
 *
 * <p>{@code customerSubject} and {@code cifCode} must come from trusted
 * authentication context. W3 must never populate them from the request body.</p>
 *
 * <p>The constructor normalizes fields whose contract allows normalization.
 * It also sorts documents by ID so downstream behavior is deterministic.</p>
 *
 * @param customerSubject trusted authenticated customer subject
 * @param cifCode trusted customer CIF code
 * @param idempotencyKey client-provided UUID v4
 * @param productCode supported product code
 * @param requestedAmount requested amount in VND
 * @param termMonths requested term
 * @param loanPurpose normalized business purpose
 * @param settlementAccountId normalized settlement account reference
 * @param documents one to five unique document references
 */
public record SubmitApplicationCommand(
        String customerSubject,
        String cifCode,
        UUID idempotencyKey,
        String productCode,
        long requestedAmount,
        int termMonths,
        String loanPurpose,
        String settlementAccountId,
        List<SubmitDocumentCommand> documents) {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;

    public SubmitApplicationCommand {
        customerSubject = requireTrustedSubject(customerSubject);
        cifCode = requireCifCode(cifCode);
        if (idempotencyKey == null || idempotencyKey.version() != 4) {
            throw new IllegalArgumentException("idempotencyKey must be a UUID v4");
        }
        if (!"CONSUMER_CASH_LOAN_V1".equals(productCode)) {
            throw new IllegalArgumentException("productCode must be CONSUMER_CASH_LOAN_V1");
        }
        if (requestedAmount < MIN_AMOUNT || requestedAmount > MAX_AMOUNT) {
            throw new IllegalArgumentException("requestedAmount is outside the allowed range");
        }
        if (!List.of(6, 12, 18, 24, 36).contains(termMonths)) {
            throw new IllegalArgumentException("termMonths is not supported");
        }

        loanPurpose = normalizeText(loanPurpose, "loanPurpose", 100);
        settlementAccountId = normalizeText(settlementAccountId, "settlementAccountId", 64);
        documents = validateAndSortDocuments(documents);
    }

    private static String requireTrustedSubject(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("customerSubject must not be blank");
        }
        if (!value.equals(value.strip()) || value.length() > 128) {
            throw new IllegalArgumentException("customerSubject has an invalid length");
        }
        return value;
    }

    private static String requireCifCode(String value) {
        if (value == null || !value.matches("^[A-Z0-9]{6,32}$")) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        return value;
    }

    private static String normalizeText(String value, String field, int maxLength) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }

        String normalized = value.strip().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(
                    field + " must not be longer than " + maxLength + " characters");
        }
        return normalized;
    }

    private static List<SubmitDocumentCommand> validateAndSortDocuments(
            List<SubmitDocumentCommand> documents) {
        if (documents == null || documents.isEmpty() || documents.size() > 5) {
            throw new IllegalArgumentException("documents must contain between 1 and 5 items");
        }

        HashSet<String> documentIds = new HashSet<>();
        for (SubmitDocumentCommand document : documents) {
            if (document == null) {
                throw new IllegalArgumentException("document must not be null");
            }
            if (!documentIds.add(document.documentId())) {
                throw new IllegalArgumentException("documentId must be unique");
            }
        }

        return documents.stream()
                .sorted((left, right) -> left.documentId().compareTo(right.documentId()))
                .toList();
    }
}

