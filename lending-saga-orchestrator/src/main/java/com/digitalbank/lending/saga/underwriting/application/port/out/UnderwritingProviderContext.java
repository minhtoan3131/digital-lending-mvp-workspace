package com.digitalbank.lending.saga.underwriting.application.port.out;

import java.util.UUID;

/**
 * Holds identity and tracing data shared across provider checks (AML, CIC, eKYC, and Rule Engine).
 *
 * <p><b>Security Note:</b> This object does not contain the customer's JWT token because provider
 * checks run as a background process. Instead, it identifies the customer using the validated
 * CIF code ({@code customerReference}) linked to the loan application.</p>
 *
 * @param underwritingExecutionId Unique ID for the background underwriting process.
 * @param loanApplicationId Unique ID of the loan application.
 * @param correlationId Tracing ID used to follow logs across all services.
 * @param customerReference Validated customer CIF code (format: 6 to 32 uppercase letters or numbers).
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