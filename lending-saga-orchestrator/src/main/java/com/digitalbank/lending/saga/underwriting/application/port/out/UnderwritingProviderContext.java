package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.util.UUID;

/**
 * Identity and tracing data shared by all provider checks.
 *
 * <p>It has no customer JWT, because provider checks run in the background. The customer is
 * identified by the validated CIF code in {@code customerReference}.</p>
 */
public record UnderwritingProviderContext(
        UUID underwritingExecutionId,
        UUID loanApplicationId,
        UUID correlationId,
        String customerReference) {

    public UnderwritingProviderContext {
        requireUuid(underwritingExecutionId, "underwritingExecutionId");
        requireUuid(loanApplicationId, "loanApplicationId");
        requireUuid(correlationId, "correlationId");
        if (customerReference == null
                || !customerReference.matches("^[A-Z0-9]{6,32}$")) {
            throw new IllegalArgumentException("customerReference has an invalid format");
        }
    }

    private static void requireUuid(UUID value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
    }
}