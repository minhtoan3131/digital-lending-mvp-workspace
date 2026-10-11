package com.digitalbank.lending.saga.loanapplication.api;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Carries the canonical identity required to read one owned loan application.
 *
 * <p>The customer identity comes from trusted headers created after token
 * validation. It must never be copied from an untrusted request body.</p>
 */
public record GetLoanApplicationQuery(
        UUID loanApplicationId,
        String customerSubject,
        String cifCode,
        UUID correlationId) {

    private static final Pattern CIF_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{6,32}$");

    public GetLoanApplicationQuery {
        requireUuidV4(loanApplicationId, "loanApplicationId");
        customerSubject = requireText(customerSubject, "customerSubject", 128);
        cifCode = requireText(cifCode, "cifCode", 32);
        if (!CIF_CODE_PATTERN.matcher(cifCode).matches()) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        requireUuidV4(correlationId, "correlationId");
    }

    @Override
    public String toString() {
        return "GetLoanApplicationQuery[loanApplicationId=" + loanApplicationId
                + ", customerSubject=REDACTED, cifCode=REDACTED, correlationId="
                + correlationId + "]";
    }

    private static void requireUuidV4(UUID value, String field) {
        if (value == null || value.version() != 4 || value.variant() != 2) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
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
                    field + " must not be longer than " + maxLength + " characters");
        }
        return value;
    }
}
