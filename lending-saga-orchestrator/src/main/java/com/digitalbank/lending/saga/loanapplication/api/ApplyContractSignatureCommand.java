package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Values for a guarded contract signature update.
 *
 * <p>It moves trusted customer identity, the expected version, the contract version and the signing
 * time from the service to the persistence layer. It has no OTP data. OTP verification is done
 * before this point.</p>
 */
public record ApplyContractSignatureCommand(
        UUID loanApplicationId,
        String customerSubject,
        String cifCode,
        long expectedVersion,
        String contractVersion,
        Instant signedAt) {

    private static final Pattern CIF_CODE_PATTERN =
            Pattern.compile("^[A-Z0-9]{6,32}$");
    private static final Pattern CONTRACT_VERSION_PATTERN =
            Pattern.compile("^[0-9]+\\.[0-9]+$");

    public ApplyContractSignatureCommand {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        customerSubject = requireText(customerSubject, "customerSubject", 128);
        cifCode = requireText(cifCode, "cifCode", 32);
        if (!CIF_CODE_PATTERN.matcher(cifCode).matches()) {
            throw new IllegalArgumentException("cifCode has an invalid format");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        contractVersion = requireText(contractVersion, "contractVersion", 16);
        if (!CONTRACT_VERSION_PATTERN.matcher(contractVersion).matches()) {
            throw new IllegalArgumentException("contractVersion has an invalid format");
        }
        if (signedAt == null) {
            throw new IllegalArgumentException("signedAt must not be null");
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
                    field + " must not be longer than " + maxLength + " characters"
            );
        }
        return value;
    }
}

