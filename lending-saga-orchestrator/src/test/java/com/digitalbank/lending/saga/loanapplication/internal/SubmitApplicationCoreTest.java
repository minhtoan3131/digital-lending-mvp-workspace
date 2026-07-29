package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects canonical command, fingerprint, initial state, and snapshot behavior.
 *
 * <p>The tests use no Spring or database because these rules are deterministic
 * application behavior. Persistence and transaction behavior are tested
 * separately with PostgreSQL.</p>
 */
class SubmitApplicationCoreTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final Instant NOW = Instant.parse("2026-07-26T00:00:00Z");
    private static final String EXPECTED_CANONICAL_JSON =
            """
            {"fingerprintVersion":1,"operationType":"SUBMIT_APPLICATION",\
            "productCode":"CONSUMER_CASH_LOAN_V1","requestedAmount":50000000,\
            "termMonths":24,"loanPurpose":"Chi tiêu cá nhân",\
            "settlementAccountId":"ACC-000001","documents":[{\
            "documentId":"DMS-OBJ-7c090f3c3fea4b58",\
            "documentType":"INCOME_PROOF"}]}\
            """;
    private static final String EXPECTED_HASH =
            "dd7e85c3537d64165da8462e7736e2c1"
                    + "118599a92ae602645332ba8b66a3fa5d";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SubmitApplicationFingerprint fingerprint =
            new SubmitApplicationFingerprint(objectMapper);
    private final JacksonSubmitApplicationSnapshotCodec snapshotCodec =
            new JacksonSubmitApplicationSnapshotCodec(objectMapper);

    @Test
    void command_ShouldNormalizePurposeAndSortDocuments_WhenInputIsValid() {
        SubmitApplicationCommand command = command(
                "  Chi   tiêu\ncá nhân  ",
                List.of(
                        document("DMS-OBJ-Z", LoanDocumentType.INCOME_PROOF),
                        document("DMS-OBJ-A", LoanDocumentType.IDENTITY_DOCUMENT)
                )
        );

        assertThat(command.loanPurpose()).isEqualTo("Chi tiêu cá nhân");
        assertThat(command.documents())
                .extracting(SubmitDocumentCommand::documentId)
                .containsExactly("DMS-OBJ-A", "DMS-OBJ-Z");
    }

    @Test
    void create_ShouldMatchGoldenCanonicalJsonAndHash_WhenCommandIsCanonical() {
        SubmitApplicationCommand command = command(
                "Chi tiêu cá nhân",
                List.of(document(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF
                ))
        );

        assertThat(fingerprint.canonicalJson(command))
                .isEqualTo(EXPECTED_CANONICAL_JSON);
        assertThat(fingerprint.create(command).version()).isEqualTo(1);
        assertThat(fingerprint.create(command).hash()).isEqualTo(EXPECTED_HASH);
    }

    @Test
    void create_ShouldReturnSameHash_WhenDocumentInputOrderDiffers() {
        SubmitApplicationCommand first = command(
                "Chi tiêu cá nhân",
                List.of(
                        document("DMS-OBJ-A", LoanDocumentType.IDENTITY_DOCUMENT),
                        document("DMS-OBJ-Z", LoanDocumentType.INCOME_PROOF)
                )
        );
        SubmitApplicationCommand second = command(
                "  Chi   tiêu cá nhân ",
                List.of(
                        document("DMS-OBJ-Z", LoanDocumentType.INCOME_PROOF),
                        document("DMS-OBJ-A", LoanDocumentType.IDENTITY_DOCUMENT)
                )
        );

        assertThat(fingerprint.create(first)).isEqualTo(fingerprint.create(second));
    }

    @Test
    void create_ShouldReturnDifferentHash_WhenDocumentTypeChanges() {
        SubmitApplicationCommand first = command(
                "Chi tiêu cá nhân",
                List.of(document("DMS-OBJ-A", LoanDocumentType.IDENTITY_DOCUMENT))
        );
        SubmitApplicationCommand second = command(
                "Chi tiêu cá nhân",
                List.of(document("DMS-OBJ-A", LoanDocumentType.INCOME_PROOF))
        );

        assertThat(fingerprint.create(first).hash())
                .isNotEqualTo(fingerprint.create(second).hash());
    }

    @Test
    void factory_ShouldCreateExactInitialState_WhenCommandIsValid() {
        IdGenerator fixedIdGenerator = () -> APPLICATION_ID;
        LoanApplicationFactory factory = new LoanApplicationFactory(
                fixedIdGenerator
        );

        LoanApplicationData application = factory.create(
                command(
                        "Chi tiêu cá nhân",
                        List.of(document(
                                "DMS-OBJ-A",
                                LoanDocumentType.INCOME_PROOF
                        ))
                ),
                NOW
        );

        assertThat(application.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(application.applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);
        assertThat(application.approvedAmount()).isNull();
        assertThat(application.currency()).isEqualTo("VND");
        assertThat(application.contractSigned()).isFalse();
        assertThat(application.contractVersion()).isNull();
        assertThat(application.contractSignedAt()).isNull();
        assertThat(application.submittedAt()).isEqualTo(NOW);
        assertThat(application.version()).isZero();
        assertThat(application.documents()).hasSize(1);
    }

    @Test
    void snapshot_ShouldRoundTripStableAcceptance_WhenDataIsValid() {
        SubmitApplicationAcceptance expected = new SubmitApplicationAcceptance(
                APPLICATION_ID,
                LoanApplicationStatus.PENDING_EVALUATION,
                NOW
        );

        EncodedSubmitApplicationSnapshot encoded = snapshotCodec.encode(expected);

        assertThat(encoded.schemaVersion()).isEqualTo(1);
        assertThat(snapshotCodec.decode(encoded.json(), encoded.schemaVersion()))
                .isEqualTo(expected);
        assertThat(encoded.json())
                .doesNotContain("customer-user-001", "ACC-000001", "loanPurpose");
    }

    @Test
    void snapshot_ShouldFailClosed_WhenUnknownFieldExists() {
        String invalidSnapshot =
                """
                {
                  "schemaVersion": 1,
                  "resultType": "SUBMIT_APPLICATION_ACCEPTED",
                  "loanApplicationId": "11111111-1111-4111-8111-111111111111",
                  "applicationStatus": "PENDING_EVALUATION",
                  "submittedAt": "2026-07-26T00:00:00Z",
                  "customerSubject": "must-not-be-here"
                }
                """;

        assertThatThrownBy(() -> snapshotCodec.decode(invalidSnapshot, 1))
                .isInstanceOf(IdempotencyReplayUnavailableException.class)
                .hasMessage("Submit application snapshot fields are invalid");
    }

    @Test
    void snapshot_ShouldFailClosed_WhenRecordIsFailed() {
        SubmitApplicationIdempotencyResolver resolver =
                new SubmitApplicationIdempotencyResolver(snapshotCodec);
        IdempotencyRecordData failed = new IdempotencyRecordData(
                UUID.fromString("33333333-3333-4333-8333-333333333333"),
                new LogicalIdempotencyKey(
                        "customer-user-001",
                        IdempotencyOperationType.SUBMIT_APPLICATION,
                        IDEMPOTENCY_KEY
                ),
                EXPECTED_HASH,
                1,
                IdempotencyProcessingStatus.FAILED,
                null,
                null,
                "{}",
                1,
                null,
                0,
                NOW,
                NOW
        );

        assertThatThrownBy(() -> resolver.resolve(
                failed,
                new RequestFingerprint(1, EXPECTED_HASH)
        ))
                .isInstanceOf(IdempotencyReplayUnavailableException.class)
                .hasMessageContaining("FAILED idempotency replay is not supported");
    }

    private static SubmitApplicationCommand command(
            String loanPurpose,
            List<SubmitDocumentCommand> documents) {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                IDEMPOTENCY_KEY,
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                loanPurpose,
                "ACC-000001",
                documents
        );
    }

    private static SubmitDocumentCommand document(
            String documentId,
            LoanDocumentType documentType) {
        return new SubmitDocumentCommand(documentId, documentType);
    }
}

