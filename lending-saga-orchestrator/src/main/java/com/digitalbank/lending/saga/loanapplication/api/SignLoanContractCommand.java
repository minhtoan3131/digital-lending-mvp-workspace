package com.digitalbank.lending.saga.loanapplication.api;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Carries canonical contract signing input and trusted customer identity.
 *
 * <p>The OTP is transient sensitive data. Callers must not log this command,
 * and the custom {@link #toString()} always redacts the OTP and customer identity.</p>
 */
public record SignLoanContractCommand(
        UUID loanApplicationId,
        String customerSubject,
        String cifCode,
        UUID correlationId,
        String contractVersion,
        String otpCode) {

    private static final Pattern CIF_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{6,32}$");
    private static final Pattern CONTRACT_VERSION_PATTERN =
            Pattern.compile("^[0-9]+\\.[0-9]+$");
    private static final Pattern OTP_PATTERN = Pattern.compile("^[0-9]{6}$");

    public SignLoanContractCommand {
        requireUuidV4(loanApplicationId, "loanApplicationId");
        customerSubject = requireText(customerSubject, "customerSubject", 128);
        cifCode = requireText(cifCode, "cifCode", 32);
        if (!CIF_CODE_PATTERN.matcher(cifCode).matches()) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        requireUuidV4(correlationId, "correlationId");
        contractVersion = requireText(contractVersion, "contractVersion", 16);
        if (!CONTRACT_VERSION_PATTERN.matcher(contractVersion).matches()) {
            throw new IllegalArgumentException("contractVersion has an invalid format");
        }
        if (otpCode == null || !OTP_PATTERN.matcher(otpCode).matches()) {
            throw new IllegalArgumentException("otpCode must contain exactly six digits");
        }
    }

    @Override
    public String toString() {
        return "SignLoanContractCommand[loanApplicationId=" + loanApplicationId
                + ", customerSubject=REDACTED, cifCode=REDACTED, correlationId="
                + correlationId + ", contractVersion=" + contractVersion
                + ", otpCode=REDACTED]";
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
