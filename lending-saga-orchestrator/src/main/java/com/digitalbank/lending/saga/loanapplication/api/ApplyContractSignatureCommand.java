package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Immutable command carrying parameters required for guarded contract signature updates.
 *
 * <p>Transfers trusted customer identity, optimistic concurrency version, exact contract
 * version, and signing timestamp from the application service to the persistence layer.
 * Enforces strict boundary validation at instantiation to guarantee fail-fast behavior
 * before database interaction.</p>
 *
 * <p>This command strictly excludes one-time password (OTP) data. OTP verification is
 * a transient business decision handled entirely prior to entering the persistence boundary.</p>
 *
 * @param loanApplicationId unique identifier of the target loan application
 * @param customerSubject trusted principal subject extracted from the verified customer context
 * @param cifCode trusted Core Banking CIF code extracted from the verified customer context
 * @param expectedVersion optimistic locking version observed when reading the application
 * @param contractVersion exact business contract version requested for signing
 * @param signedAt signing timestamp determined by the application boundary clock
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

    /**
     * Compact constructor validating boundary constraints for all parameters.
     *
     * @throws IllegalArgumentException if any parameter is null, blank, untrimmed,
     *                                  exceeds length bounds, or violates format regex
     */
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

    /**
     * Validates and returns text ensuring non-null, non-blank, trimmed, and bounded length.
     *
     * @param value the string value to validate
     * @param field the field name used for diagnostic exception messages
     * @param maxLength the maximum allowable string length
     * @return the validated string
     * @throws IllegalArgumentException if validation rules are violated
     */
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

