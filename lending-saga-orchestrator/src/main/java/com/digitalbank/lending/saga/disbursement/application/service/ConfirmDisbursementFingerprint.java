package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * A comparable summary of a confirmation request.
 *
 * <p>It hashes only the application ID and the amount. It does not hash the identity, the key or
 * the correlation ID. The identity is already part of the idempotency key.</p>
 */
record ConfirmDisbursementFingerprint(int version, String hash) {

    static final int CURRENT_VERSION = 1;

    ConfirmDisbursementFingerprint {
        if (version <= 0) {
            throw new IllegalArgumentException("version must be positive");
        }
        if (hash == null || !hash.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException("hash must be a lowercase SHA-256 value");
        }
    }

    static ConfirmDisbursementFingerprint from(ConfirmDisbursementCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        String canonical = CURRENT_VERSION + "|" + command.loanApplicationId()
                + "|" + command.approvedAmount();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return new ConfirmDisbursementFingerprint(
                    CURRENT_VERSION, HexFormat.of().formatHex(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
