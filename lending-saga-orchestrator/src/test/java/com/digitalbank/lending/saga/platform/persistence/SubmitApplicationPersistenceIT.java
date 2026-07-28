package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Tests VS-04 W1 persistence with PostgreSQL and real Spring transactions.
 *
 * <p>The suite protects entity mapping, document cascade, logical idempotency
 * uniqueness, JSONB replay data, and important database constraints. Direct
 * JDBC is used only when the test must bypass Java validation and prove that
 * PostgreSQL rejects invalid state by itself.</p>
 */
class SubmitApplicationPersistenceIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-07-26T00:00:00Z");
    private static final Instant COMPLETED_AT =
            Instant.parse("2026-07-26T00:00:01Z");
    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String DOCUMENT_ID =
            "DMS-OBJ-7c090f3c3fea4b58";
    private static final String REQUEST_HASH =
            "dd7e85c3537d64165da8462e7736e2c1"
                    + "118599a92ae602645332ba8b66a3fa5d";
    private static final String SNAPSHOT =
            """
            {
              "schemaVersion": 1,
              "resultType": "SUBMIT_APPLICATION_ACCEPTED",
              "loanApplicationId": "11111111-1111-4111-8111-111111111111",
              "applicationStatus": "PENDING_EVALUATION",
              "submittedAt": "2026-07-26T00:00:00Z"
            }
            """;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Test
    void insert_ShouldPersistApplicationAndDocuments_WhenDataIsValid() {
        LoanApplicationData stored = loanApplicationStore.insert(application());

        assertThat(stored.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(stored.customerSubject()).isEqualTo("customer-user-001");
        assertThat(stored.cifCode()).isEqualTo("CIF000001");
        assertThat(stored.applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);
        assertThat(stored.approvedAmount()).isNull();
        assertThat(stored.contractSigned()).isFalse();
        assertThat(stored.version()).isZero();
        assertThat(stored.documents())
                .extracting(LoanDocumentReferenceData::documentId)
                .containsExactly(DOCUMENT_ID);

        assertThat(loanApplicationStore.findById(APPLICATION_ID))
                .contains(stored);
        assertThat(loanApplicationStore.count()).isEqualTo(1);

        Integer documentCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM loan_document_reference
                WHERE loan_application_id = ?
                """,
                Integer.class,
                APPLICATION_ID
        );
        assertThat(documentCount).isEqualTo(1);
    }

    @Test
    void insert_ShouldPersistFiveDocuments_WhenBoundaryIsValid() {
        LoanApplicationData stored = loanApplicationStore.insert(
                application(
                        List.of(
                                document("DMS-OBJ-1"),
                                document("DMS-OBJ-2"),
                                document("DMS-OBJ-3"),
                                document("DMS-OBJ-4"),
                                document("DMS-OBJ-5")
                        )
                )
        );

        assertThat(stored.documents())
                .extracting(LoanDocumentReferenceData::documentId)
                .containsExactly(
                        "DMS-OBJ-1",
                        "DMS-OBJ-2",
                        "DMS-OBJ-3",
                        "DMS-OBJ-4",
                        "DMS-OBJ-5"
                );
    }

    @Test
    void database_ShouldRejectDuplicateDocument_WhenApplicationAlreadyHasReference() {
        loanApplicationStore.insert(application());

        // Bypass the application model to prove the database unique constraint
        // is a real safety boundary for concurrent or non-JPA writes.
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO loan_document_reference (
                    id,
                    loan_application_id,
                    document_id,
                    document_type,
                    created_at
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.fromString("33333333-3333-4333-8333-333333333333"),
                APPLICATION_ID,
                DOCUMENT_ID,
                "INCOME_PROOF",
                Timestamp.from(NOW)
        ))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class
        )).isEqualTo(1);
    }

    @Test
    void insertProcessing_ShouldRejectDuplicateLogicalRequest() {
        NewIdempotencyRecord newRecord = newIdempotencyRecord();
        idempotencyRecordStore.insertProcessing(newRecord);

        assertThatThrownBy(
                () -> idempotencyRecordStore.insertProcessing(newRecord)
        ).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void complete_ShouldPersistResourceAndJsonSnapshot_WhenRecordIsProcessing() {
        IdempotencyRecordData processing =
                idempotencyRecordStore.insertProcessing(
                        newIdempotencyRecord()
                );

        IdempotencyRecordData completed = idempotencyRecordStore.complete(
                processing.idempotencyRecordId(),
                new IdempotencyCompletion(
                        IdempotencyResourceType.LOAN_APPLICATION,
                        APPLICATION_ID,
                        SNAPSHOT,
                        1
                ),
                COMPLETED_AT
        );

        assertThat(completed.processingStatus())
                .isEqualTo(IdempotencyProcessingStatus.COMPLETED);
        assertThat(completed.resourceId()).isEqualTo(APPLICATION_ID);
        assertThat(completed.responseSnapshot()).contains(
                "SUBMIT_APPLICATION_ACCEPTED"
        );
        assertThat(completed.snapshotSchemaVersion()).isEqualTo(1);
        assertThat(completed.updatedAt()).isEqualTo(COMPLETED_AT);

        IdempotencyRecordData reloaded = idempotencyRecordStore
                .find(logicalKey())
                .orElseThrow();
        assertThat(reloaded.logicalKey()).isEqualTo(completed.logicalKey());
        assertThat(reloaded.requestHash()).isEqualTo(completed.requestHash());
        assertThat(reloaded.processingStatus())
                .isEqualTo(IdempotencyProcessingStatus.COMPLETED);
        assertThat(reloaded.resourceId()).isEqualTo(APPLICATION_ID);
        assertThat(reloaded.responseSnapshot()).contains(
                "SUBMIT_APPLICATION_ACCEPTED"
        );
        assertThat(reloaded.snapshotSchemaVersion()).isEqualTo(1);

        String snapshotResultType = jdbcTemplate.queryForObject(
                """
                SELECT response_snapshot ->> 'resultType'
                FROM idempotency_record
                WHERE id = ?
                """,
                String.class,
                completed.idempotencyRecordId()
        );
        assertThat(snapshotResultType)
                .isEqualTo("SUBMIT_APPLICATION_ACCEPTED");
    }

    @Test
    void database_ShouldRejectCompletedRecord_WhenSnapshotIsMissing() {
        // Insert invalid state directly because IdempotencyRecordData would
        // reject it before PostgreSQL receives the statement.
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO idempotency_record (
                    id,
                    version,
                    principal_id,
                    operation_type,
                    idempotency_key,
                    request_hash,
                    fingerprint_version,
                    processing_status,
                    resource_type,
                    resource_id,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.fromString("44444444-4444-4444-8444-444444444444"),
                0L,
                "customer-user-001",
                "SUBMIT_APPLICATION",
                IDEMPOTENCY_KEY,
                REQUEST_HASH,
                1,
                "COMPLETED",
                "LOAN_APPLICATION",
                APPLICATION_ID,
                Timestamp.from(NOW),
                Timestamp.from(NOW)
        )).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(idempotencyRecordStore.count()).isZero();
    }

    private static LoanApplicationData application() {
        return application(List.of(document(DOCUMENT_ID)));
    }

    private static LoanApplicationData application(
            List<LoanDocumentReferenceData> documents
    ) {
        return new LoanApplicationData(
                APPLICATION_ID,
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                null,
                "VND",
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                LoanApplicationStatus.PENDING_EVALUATION,
                false,
                null,
                null,
                NOW,
                0,
                NOW,
                NOW,
                documents
        );
    }

    private static LoanDocumentReferenceData document(String documentId) {
        return new LoanDocumentReferenceData(
                documentId,
                LoanDocumentType.INCOME_PROOF,
                NOW
        );
    }

    private static NewIdempotencyRecord newIdempotencyRecord() {
        return new NewIdempotencyRecord(
                logicalKey(),
                REQUEST_HASH,
                1,
                NOW,
                null
        );
    }

    private static LogicalIdempotencyKey logicalKey() {
        return new LogicalIdempotencyKey(
                "customer-user-001",
                IdempotencyOperationType.SUBMIT_APPLICATION,
                IDEMPOTENCY_KEY
        );
    }
}
