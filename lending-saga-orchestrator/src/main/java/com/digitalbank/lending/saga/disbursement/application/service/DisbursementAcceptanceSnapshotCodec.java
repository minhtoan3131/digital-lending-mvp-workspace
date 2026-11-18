package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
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
 * Writes and reads the replay snapshot of an accepted confirmation.
 *
 * <p>The snapshot has a schema version. If a field changes, raise the version and keep a branch
 * that reads the old version. Invalid stored data is rejected. It is never rebuilt from the
 * current application state.</p>
 */
@Component
final class DisbursementAcceptanceSnapshotCodec {

    static final int SCHEMA_VERSION = 1;

    private static final String RESULT_TYPE = "CONFIRM_DISBURSEMENT_ACCEPTED";
    private static final Set<String> FIELD_NAMES = Set.of(
            "schemaVersion",
            "resultType",
            "loanApplicationId",
            "disbursementTransactionId",
            "applicationStatus",
            "acceptedAt");

    private final ObjectMapper objectMapper;

    DisbursementAcceptanceSnapshotCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    IdempotencyCompletion toCompletion(DisbursementAcceptance acceptance) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("resultType", RESULT_TYPE);
        root.put("loanApplicationId", acceptance.loanApplicationId().toString());
        root.put("disbursementTransactionId", acceptance.disbursementTransactionId().toString());
        root.put("applicationStatus", acceptance.applicationStatus().name());
        root.put("acceptedAt", acceptance.acceptedAt().toString());

        try {
            return new IdempotencyCompletion(
                    IdempotencyResourceType.DISBURSEMENT_TRANSACTION,
                    acceptance.disbursementTransactionId(),
                    objectMapper.writeValueAsString(root),
                    SCHEMA_VERSION);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Failed to encode the disbursement acceptance snapshot", exception);
        }
    }

    /**
     * @throws IdempotencyReplayUnavailableException when the snapshot is invalid or does not match
     * the transaction linked to the record
     */
    DisbursementAcceptance fromRecord(IdempotencyRecordData record) {
        Integer schemaVersion = record.snapshotSchemaVersion();
        if (schemaVersion == null || schemaVersion != SCHEMA_VERSION) {
            throw unavailable("The snapshot version is not supported");
        }

        try {
            JsonNode root = objectMapper.readTree(record.responseSnapshot());
            validateRoot(root);

            DisbursementAcceptance acceptance = new DisbursementAcceptance(
                    UUID.fromString(requiredText(root, "loanApplicationId")),
                    UUID.fromString(requiredText(root, "disbursementTransactionId")),
                    LoanApplicationStatus.valueOf(requiredText(root, "applicationStatus")),
                    Instant.parse(requiredText(root, "acceptedAt")));
            if (!acceptance.disbursementTransactionId().equals(record.resourceId())) {
                throw unavailable("The snapshot does not match the linked transaction");
            }
            return acceptance;
        } catch (IdempotencyReplayUnavailableException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IdempotencyReplayUnavailableException(
                    "The disbursement acceptance snapshot is invalid", exception);
        }
    }

    private static void validateRoot(JsonNode root) {
        if (root == null || !root.isObject()) {
            throw unavailable("The snapshot must be a JSON object");
        }
        // PostgreSQL JSONB may change whitespace and field order, so check parsed fields.
        Set<String> actualFields = new HashSet<>();
        root.fieldNames().forEachRemaining(actualFields::add);
        if (!actualFields.equals(FIELD_NAMES)) {
            throw unavailable("The snapshot fields are invalid");
        }

        JsonNode versionNode = root.get("schemaVersion");
        boolean validVersion = versionNode.isIntegralNumber()
                && versionNode.intValue() == SCHEMA_VERSION;
        if (!validVersion || !RESULT_TYPE.equals(root.get("resultType").asText(""))) {
            throw unavailable("The snapshot type is invalid");
        }
    }

    private static String requiredText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isTextual() || value.textValue().isBlank()) {
            throw unavailable("The snapshot field is invalid: " + field);
        }
        return value.textValue();
    }

    private static IdempotencyReplayUnavailableException unavailable(String message) {
        return new IdempotencyReplayUnavailableException(message);
    }
}
