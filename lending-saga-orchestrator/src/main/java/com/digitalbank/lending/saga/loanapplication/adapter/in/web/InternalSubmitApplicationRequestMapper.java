package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import com.digitalbank.lending.saga.platform.correlation.CorrelationIdResolver;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Maps validated HTTP input to the application command.
 *
 * <p>It checks UUID text and leaves business validation to {@link SubmitApplicationCommand}. It
 * never reads customer identity from the JSON body.</p>
 */
@Component
final class InternalSubmitApplicationRequestMapper {

    private final CorrelationIdResolver correlationIdResolver;

    InternalSubmitApplicationRequestMapper(
            CorrelationIdResolver correlationIdResolver) {
        this.correlationIdResolver = correlationIdResolver;
    }

    SubmitApplicationCommand toCommand(
            String customerSubject,
            String cifCode,
            String idempotencyKey,
            String correlationId,
            InternalSubmitApplicationRequest request) {
        if (!correlationIdResolver.isCanonicalUuidV4(correlationId)) {
            throw validationFailure("correlationId must be a canonical UUID v4");
        }

        UUID parsedKey = parseIdempotencyKey(idempotencyKey);
        try {
            List<SubmitDocumentCommand> documents = request.documents().stream()
                    .map(document -> new SubmitDocumentCommand(
                            document.documentId(),
                            LoanDocumentType.valueOf(document.documentType().name())
                    ))
                    .toList();

            return new SubmitApplicationCommand(
                    customerSubject,
                    cifCode,
                    parsedKey,
                    request.productCode(),
                    request.requestedAmount(),
                    request.termMonths(),
                    request.loanPurpose(),
                    request.settlementAccountId(),
                    documents
            );
        } catch (IllegalArgumentException exception) {
            throw validationFailure("submit application input is invalid");
        }
    }

    private static UUID parseIdempotencyKey(String value) {
        try {
            UUID key = UUID.fromString(value);
            if (key.version() != 4 || !key.toString().equals(value)) {
                throw new IllegalArgumentException("idempotencyKey is not canonical UUID v4");
            }
            return key;
        } catch (IllegalArgumentException exception) {
            throw new InternalSubmitApplicationRequestException(
                    InternalSubmitApplicationRequestException.Reason
                            .IDEMPOTENCY_KEY_INVALID,
                    "idempotencyKey must be a canonical UUID v4"
            );
        }
    }

    private static InternalSubmitApplicationRequestException validationFailure(
            String message) {
        return new InternalSubmitApplicationRequestException(
                InternalSubmitApplicationRequestException.Reason.VALIDATION_FAILED,
                message
        );
    }
}

