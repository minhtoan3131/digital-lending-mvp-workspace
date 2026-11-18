package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the replay snapshot: it reads back exactly what was stored, and rejects bad data.
 */
class DisbursementAcceptanceSnapshotCodecTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID TRANSACTION_ID =
            UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final Instant ACCEPTED_AT = Instant.parse("2026-11-17T10:40:00Z");

    private final DisbursementAcceptanceSnapshotCodec codec =
            new DisbursementAcceptanceSnapshotCodec(new ObjectMapper());

    @Test
    void fromRecord_ShouldReturnSameAcceptance_WhenSnapshotWasMadeByToCompletion() {
        DisbursementAcceptance acceptance = acceptance();
        IdempotencyCompletion completion = codec.toCompletion(acceptance);

        DisbursementAcceptance decoded = codec.fromRecord(completedRecord(
                completion.resourceId(),
                completion.responseSnapshot(),
                completion.snapshotSchemaVersion()));

        assertThat(completion.resourceType())
                .isEqualTo(IdempotencyResourceType.DISBURSEMENT_TRANSACTION);
        assertThat(completion.resourceId()).isEqualTo(TRANSACTION_ID);
        assertThat(decoded).isEqualTo(acceptance);
    }

    @Test
    void fromRecord_ShouldReject_WhenSchemaVersionIsUnknown() {
        IdempotencyCompletion completion = codec.toCompletion(acceptance());
        IdempotencyRecordData record =
                completedRecord(TRANSACTION_ID, completion.responseSnapshot(), 2);

        assertThatThrownBy(() -> codec.fromRecord(record))
                .isInstanceOf(IdempotencyReplayUnavailableException.class);
    }

    @Test
    void fromRecord_ShouldReject_WhenTransactionIdDoesNotMatchResourceId() {
        IdempotencyCompletion completion = codec.toCompletion(acceptance());
        UUID otherResourceId = UUID.fromString("88888888-8888-4888-8888-888888888888");
        IdempotencyRecordData record = completedRecord(
                otherResourceId,
                completion.responseSnapshot(),
                completion.snapshotSchemaVersion());

        assertThatThrownBy(() -> codec.fromRecord(record))
                .isInstanceOf(IdempotencyReplayUnavailableException.class);
    }

    @Test
    void fromRecord_ShouldReject_WhenSnapshotHasMissingField() {
        String snapshot = "{\"schemaVersion\":1,\"resultType\":\"CONFIRM_DISBURSEMENT_ACCEPTED\"}";
        IdempotencyRecordData record = completedRecord(TRANSACTION_ID, snapshot, 1);

        assertThatThrownBy(() -> codec.fromRecord(record))
                .isInstanceOf(IdempotencyReplayUnavailableException.class);
    }

    private static DisbursementAcceptance acceptance() {
        return new DisbursementAcceptance(
                APPLICATION_ID, TRANSACTION_ID, LoanApplicationStatus.DISBURSING, ACCEPTED_AT);
    }

    private static IdempotencyRecordData completedRecord(
            UUID resourceId,
            String snapshot,
            int schemaVersion) {
        return new IdempotencyRecordData(
                UUID.randomUUID(),
                new LogicalIdempotencyKey(
                        "customer-user-001",
                        IdempotencyOperationType.CONFIRM_DISBURSEMENT,
                        UUID.fromString("22222222-2222-4222-8222-222222222222")),
                "a".repeat(64),
                1,
                IdempotencyProcessingStatus.COMPLETED,
                IdempotencyResourceType.DISBURSEMENT_TRANSACTION,
                resourceId,
                snapshot,
                schemaVersion,
                null,
                1,
                ACCEPTED_AT,
                ACCEPTED_AT);
    }
}
