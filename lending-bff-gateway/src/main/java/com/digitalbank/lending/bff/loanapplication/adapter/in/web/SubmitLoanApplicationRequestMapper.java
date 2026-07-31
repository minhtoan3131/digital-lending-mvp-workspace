package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationDocumentType;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Converts a public submit request into a normalized application command.
 *
 * <p>The mapper validates rules that annotations cannot express clearly:
 * canonical UUID v4, the term allowlist, normalized text length, and duplicate
 * document IDs.</p>
 */
@Component
final class SubmitLoanApplicationRequestMapper {

    private static final Set<Integer> ALLOWED_TERMS = Set.of(6, 12, 18, 24, 36);

    /**
     * Builds a command from verified context, header data, and public JSON.
     *
     * @param context verified customer request context
     * @param rawIdempotencyKey raw public idempotency header
     * @param request Bean-validated public request body
     * @return normalized command for the application use case
     * @throws SubmitLoanApplicationRequestException when a semantic rule fails
     */
    SubmitLoanApplicationCommand toCommand(
            RequestContext context,
            String rawIdempotencyKey,
            SubmitLoanApplicationRequest request) {
        UUID idempotencyKey = parseCanonicalUuidV4(rawIdempotencyKey);

        if (!ALLOWED_TERMS.contains(request.termMonths())) {
            throw SubmitLoanApplicationRequestException.invalidRequest();
        }

        String purpose = normalizeWhitespace(request.loanPurpose(), 100);
        String accountId = normalizeWhitespace(request.settlementAccountId(), 64);
        List<SubmitLoanApplicationCommand.DocumentReference> documents =
                mapDocuments(request.documents());

        return new SubmitLoanApplicationCommand(
                context,
                idempotencyKey,
                request.productCode(),
                request.requestedAmount(),
                request.termMonths(),
                purpose,
                accountId,
                documents);
    }

    private static List<SubmitLoanApplicationCommand.DocumentReference> mapDocuments(
            List<SubmitLoanApplicationRequest.DocumentReference> requestDocuments) {
        List<SubmitLoanApplicationCommand.DocumentReference> documents =
                new ArrayList<>(requestDocuments.size());
        Set<String> seenDocumentIds = new HashSet<>();

        for (SubmitLoanApplicationRequest.DocumentReference requestDocument : requestDocuments) {
            String documentId = normalizeText(requestDocument.documentId(), 64);
            if (!seenDocumentIds.add(documentId)) {
                throw SubmitLoanApplicationRequestException.invalidRequest();
            }

            documents.add(new SubmitLoanApplicationCommand.DocumentReference(
                    documentId,
                    LoanApplicationDocumentType.valueOf(
                            requestDocument.documentType().name())));
        }

        return List.copyOf(documents);
    }

    private static UUID parseCanonicalUuidV4(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw SubmitLoanApplicationRequestException.invalidIdempotencyKey();
        }

        try {
            UUID value = UUID.fromString(rawValue);
            if (value.version() != 4 || !value.toString().equals(rawValue)) {
                throw SubmitLoanApplicationRequestException.invalidIdempotencyKey();
            }
            return value;
        } catch (IllegalArgumentException exception) {
            throw SubmitLoanApplicationRequestException.invalidIdempotencyKey();
        }
    }

    /**
     * Normalizes customer-entered business text before it crosses the BFF boundary.
     *
     * <p>The same rule is applied by Saga before fingerprinting and persistence:
     * remove leading and trailing whitespace, collapse repeated whitespace, then
     * validate the normalized length.</p>
     */
    private static String normalizeWhitespace(String rawValue, int maxLength) {
        String normalized = rawValue.strip().replaceAll("\\s+", " ");
        validateNormalizedText(normalized, maxLength);
        return normalized;
    }

    /**
     * Trims an opaque identifier without changing characters inside the value.
     */
    private static String normalizeText(String rawValue, int maxLength) {
        String normalized = rawValue.strip();
        validateNormalizedText(normalized, maxLength);
        return normalized;
    }

    private static void validateNormalizedText(String value, int maxLength) {
        if (value.isBlank() || value.length() > maxLength) {
            throw SubmitLoanApplicationRequestException.invalidRequest();
        }
    }
}

