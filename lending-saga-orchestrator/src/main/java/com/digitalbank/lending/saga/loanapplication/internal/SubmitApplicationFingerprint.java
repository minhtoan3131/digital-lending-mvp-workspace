package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Creates the version 1 fingerprint for submit application commands.
 *
 * <p>The component writes fields in a fixed order and sorts documents by ID.
 * It does not hash identity, idempotency key, correlation, token, or time.</p>
 */
@Component
final class SubmitApplicationFingerprint {

    static final int VERSION = 1;

    private final ObjectMapper objectMapper;

    SubmitApplicationFingerprint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Hashes the canonical UTF-8 representation with SHA-256.
     *
     * @param command canonical submit command
     * @return fingerprint version and lowercase hexadecimal hash
     */
    RequestFingerprint create(SubmitApplicationCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }

        byte[] canonicalBytes = canonicalBytes(command);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String hash = HexFormat.of().formatHex(digest.digest(canonicalBytes));
            return new RequestFingerprint(VERSION, hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    /**
     * Returns canonical JSON for a golden test in this package.
     *
     * <p>Production code must use {@link #create(SubmitApplicationCommand)}
     * and must not log this JSON because it contains business input.</p>
     */
    String canonicalJson(SubmitApplicationCommand command) {
        return new String(canonicalBytes(command), StandardCharsets.UTF_8);
    }

    private byte[] canonicalBytes(SubmitApplicationCommand command) {
        List<SubmitDocumentCommand> documents = command.documents().stream()
                .sorted(Comparator.comparing(SubmitDocumentCommand::documentId))
                .toList();

        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (JsonGenerator json = objectMapper.getFactory().createGenerator(output)) {
                json.writeStartObject();
                json.writeNumberField("fingerprintVersion", VERSION);
                json.writeStringField("operationType", "SUBMIT_APPLICATION");
                json.writeStringField("productCode", command.productCode());
                json.writeNumberField("requestedAmount", command.requestedAmount());
                json.writeNumberField("termMonths", command.termMonths());
                json.writeStringField("loanPurpose", command.loanPurpose());
                json.writeStringField("settlementAccountId", command.settlementAccountId());
                json.writeArrayFieldStart("documents");
                for (SubmitDocumentCommand document : documents) {
                    json.writeStartObject();
                    json.writeStringField("documentId", document.documentId());
                    json.writeStringField("documentType", document.documentType().name());
                    json.writeEndObject();
                }
                json.writeEndArray();
                json.writeEndObject();
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to create the request fingerprint", exception);
        }
    }
}

/**
 * Holds the durable fingerprint identity stored with an idempotency record.
 *
 * @param version canonical representation version
 * @param hash lowercase SHA-256 value
 */
record RequestFingerprint(int version, String hash) {

    RequestFingerprint {
        if (version <= 0) {
            throw new IllegalArgumentException("version must be positive");
        }
        if (hash == null || !hash.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException("hash must be a lowercase SHA-256 value");
        }
    }
}

