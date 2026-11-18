package com.digitalbank.lending.saga.disbursement.application.port.in;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Input of one disbursement confirmation, with the trusted customer identity.
 *
 * <p>The approved amount is the amount the customer saw. It is only compared with the saved
 * amount. It is never paid out. {@link #toString()} hides the identity and the amount.</p>
 */
public record ConfirmDisbursementCommand(
        UUID loanApplicationId,
        String customerSubject,
        String cifCode,
        UUID correlationId,
        UUID idempotencyKey,
        long approvedAmount) {

    private static final Pattern CIF_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{6,32}$");

    public ConfirmDisbursementCommand {
        requireUuidV4(loanApplicationId, "loanApplicationId");
        customerSubject = requireText(customerSubject, "customerSubject", 128);
        cifCode = requireText(cifCode, "cifCode", 32);
        if (!CIF_CODE_PATTERN.matcher(cifCode).matches()) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        requireUuidV4(correlationId, "correlationId");
        requireUuidV4(idempotencyKey, "idempotencyKey");
        if (approvedAmount <= 0) {
            throw new IllegalArgumentException("approvedAmount must be positive");
        }
    }

    @Override
    public String toString() {
        return "ConfirmDisbursementCommand[loanApplicationId=" + loanApplicationId
                + ", customerSubject=REDACTED, cifCode=REDACTED, correlationId=" + correlationId
                + ", idempotencyKey=" + idempotencyKey + ", approvedAmount=REDACTED]";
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
