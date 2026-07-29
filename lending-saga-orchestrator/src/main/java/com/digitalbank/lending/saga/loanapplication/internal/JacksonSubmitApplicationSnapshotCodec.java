package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Encodes and decodes the stable submit application acceptance snapshot.
 *
 * <p>The decoder checks the column schema version, JSON schema version,
 * result type, exact field set, and required values. Invalid durable data is
 * rejected instead of being rebuilt from current application state.</p>
 */
@Component
final class JacksonSubmitApplicationSnapshotCodec
        implements SubmitApplicationSnapshotCodec {

    private static final int SCHEMA_VERSION = 1;
    private static final String RESULT_TYPE = "SUBMIT_APPLICATION_ACCEPTED";
    private static final Set<String> FIELD_NAMES = Set.of(
            "schemaVersion",
            "resultType",
            "loanApplicationId",
            "applicationStatus",
            "submittedAt"
    );

    private final ObjectMapper objectMapper;

    JacksonSubmitApplicationSnapshotCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public EncodedSubmitApplicationSnapshot encode(
            SubmitApplicationAcceptance acceptance) {
        if (acceptance == null) {
            throw new IllegalArgumentException("acceptance must not be null");
        }

        ObjectNode root = objectMapper.createObjectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("resultType", RESULT_TYPE);
        root.put("loanApplicationId", acceptance.loanApplicationId().toString());
        root.put("applicationStatus", acceptance.applicationStatus().name());
        root.put("submittedAt", acceptance.submittedAt().toString());

        try {
            return new EncodedSubmitApplicationSnapshot(
                    objectMapper.writeValueAsString(root),
                    SCHEMA_VERSION
            );
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Failed to encode the submit application snapshot",
                    exception
            );
        }
    }

    @Override
    public SubmitApplicationAcceptance decode(String json, int schemaVersion) {
        if (schemaVersion != SCHEMA_VERSION) {
            throw unavailable("Unsupported submit application snapshot version");
        }
        if (json == null || json.isBlank()) {
            throw unavailable("Submit application snapshot must not be blank");
        }

        try {
            JsonNode root = objectMapper.readTree(json);
            validateRoot(root);

            JsonNode versionNode = root.get("schemaVersion");
            String resultType = root.path("resultType").asText("");
            boolean validVersion = versionNode != null
                    && versionNode.isIntegralNumber()
                    && versionNode.intValue() == SCHEMA_VERSION;
            if (!validVersion || !RESULT_TYPE.equals(resultType)) {
                throw unavailable("Submit application snapshot type is invalid");
            }

            UUID applicationId = UUID.fromString(
                    requiredText(root, "loanApplicationId")
            );
            LoanApplicationStatus status = LoanApplicationStatus.valueOf(
                    requiredText(root, "applicationStatus")
            );
            Instant submittedAt = Instant.parse(requiredText(root, "submittedAt"));

            return new SubmitApplicationAcceptance(
                    applicationId,
                    status,
                    submittedAt
            );
        } catch (IdempotencyReplayUnavailableException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IdempotencyReplayUnavailableException(
                    "Submit application snapshot is invalid",
                    exception
            );
        }
    }

    /**
     * Validates the structural contract of a parsed snapshot.
     *
     * <p>PostgreSQL JSONB may normalize whitespace and field order. Therefore,
     * this method validates the parsed JSON object instead of comparing the
     * stored JSON string.</p>
     *
     * <p>The root must be an object containing exactly the expected field names.
     * Field order does not matter. Field values are validated separately by
     * {@link #decode(String, int)}.</p>
     *
     * @param root parsed snapshot root
     * @throws IdempotencyReplayUnavailableException when the root structure or
     *         field set is invalid
     */
    private static void validateRoot(JsonNode root) {
        if (root == null || !root.isObject()) {
            throw unavailable("Submit application snapshot must be a JSON object");
        }

        HashSet<String> actualFields = new HashSet<>();
        root.fieldNames().forEachRemaining(actualFields::add);
        if (!actualFields.equals(FIELD_NAMES)) {
            throw unavailable("Submit application snapshot fields are invalid");
        }
    }

    private static String requiredText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isTextual() || value.textValue().isBlank()) {
            throw unavailable("Submit application snapshot field is invalid: " + field);
        }
        return value.textValue();
    }

    private static IdempotencyReplayUnavailableException unavailable(String message) {
        return new IdempotencyReplayUnavailableException(message);
    }
}

/**
 * Defines the stable snapshot boundary used by the submit transaction and replay path.
 */
interface SubmitApplicationSnapshotCodec {

    EncodedSubmitApplicationSnapshot encode(SubmitApplicationAcceptance acceptance);

    SubmitApplicationAcceptance decode(String json, int schemaVersion);
}

/**
 * Holds JSON and its external schema version for durable persistence.
 *
 * @param json client-safe snapshot JSON
 * @param schemaVersion snapshot schema version
 */
record EncodedSubmitApplicationSnapshot(String json, int schemaVersion) {

    EncodedSubmitApplicationSnapshot {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("json must not be blank");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("schemaVersion must be positive");
        }
    }
}

