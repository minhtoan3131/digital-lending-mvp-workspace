package com.digitalbank.lending.saga.loanapplication.internal;

import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.CUSTOMER_A;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.CUSTOMER_A_CIF;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.CUSTOMER_B;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.CUSTOMER_B_CIF;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.command;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandForCustomer;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithAccount;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithCif;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithDocumentId;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithDocumentType;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithPurpose;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithTerm;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.logicalKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRequestInProgressException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects durable submit decisions and logical-request isolation.
 *
 * <p>The tests use the real use case, transaction boundary, JPA adapters, and
 * PostgreSQL. Assertions compare complete records before and after rejection
 * so a conflict cannot silently change a hash, snapshot, resource link, or
 * application field.</p>
 */
class SubmitApplicationIdempotencyIT extends AbstractSagaSpringBootIT {

    private static final Instant PROCESSING_AT =
            Instant.parse("2026-07-26T00:00:00Z");

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private SubmitApplicationFingerprint fingerprint;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    /**
     * Verifies stable replay without creating a second durable resource.
     */
    @Test
    void submit_ShouldReplayExactAcceptance_WhenKeyAndPayloadAreRepeated() {
        SubmitApplicationResult original = submitApplicationUseCase.submit(command());
        IdempotencyRecordData recordBefore =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();

        SubmitApplicationResult replay = submitApplicationUseCase.submit(command());
        IdempotencyRecordData recordAfter =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();

        assertThat(original.replayed()).isFalse();
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.acceptance()).isEqualTo(original.acceptance());
        assertThat(recordAfter).isEqualTo(recordBefore);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);
    }

    /**
     * Verifies that every representative semantic change is a payload conflict
     * and cannot mutate the original durable state.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("conflictingCommandCases")
    void submit_ShouldKeepOriginalState_WhenAHashedBusinessFieldChanges(
            String caseName,
            SubmitApplicationCommand conflictingCommand) {
        SubmitApplicationResult original = submitApplicationUseCase.submit(command());
        IdempotencyRecordData recordBefore =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();
        LoanApplicationData applicationBefore = loanApplicationStore
                .findById(original.acceptance().loanApplicationId())
                .orElseThrow();
        int documentsBefore = documentCount();

        assertThatThrownBy(() -> submitApplicationUseCase.submit(conflictingCommand))
                .isInstanceOf(IdempotencyPayloadConflictException.class);

        IdempotencyRecordData recordAfter =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();
        LoanApplicationData applicationAfter = loanApplicationStore
                .findById(original.acceptance().loanApplicationId())
                .orElseThrow();

        assertThat(recordAfter).isEqualTo(recordBefore);
        assertThat(applicationAfter).isEqualTo(applicationBefore);
        assertThat(documentCount()).isEqualTo(documentsBefore);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void submit_ShouldReportInProgress_WhenMatchingProcessingRecordExists() {
        SubmitApplicationCommand command = command();
        RequestFingerprint requestFingerprint = fingerprint.create(command);
        idempotencyRecordStore.insertProcessing(
                processingRecord(logicalKey(), requestFingerprint));

        IdempotencyRecordData before =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();

        assertThatThrownBy(() -> submitApplicationUseCase.submit(command))
                .isInstanceOf(IdempotencyRequestInProgressException.class);

        assertThat(idempotencyRecordStore.find(logicalKey())).contains(before);
        assertThat(loanApplicationStore.count()).isZero();
        assertThat(documentCount()).isZero();
    }

    @Test
    void submit_ShouldReportConflict_WhenDifferentPayloadUsesProcessingKey() {
        RequestFingerprint originalFingerprint = fingerprint.create(command());
        idempotencyRecordStore.insertProcessing(
                processingRecord(logicalKey(), originalFingerprint));

        IdempotencyRecordData before =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();

        assertThatThrownBy(() -> submitApplicationUseCase.submit(command(60_000_000L)))
                .isInstanceOf(IdempotencyPayloadConflictException.class);

        assertThat(idempotencyRecordStore.find(logicalKey())).contains(before);
        assertThat(loanApplicationStore.count()).isZero();
        assertThat(documentCount()).isZero();
    }

    /**
     * Verifies that customer subject is part of the logical idempotency key.
     */
    @Test
    void submit_ShouldCreateIndependentApplications_WhenCustomersShareClientKey() {
        SubmitApplicationResult customerA = submitApplicationUseCase.submit(
                commandForCustomer(CUSTOMER_A, CUSTOMER_A_CIF));
        SubmitApplicationResult customerB = submitApplicationUseCase.submit(
                commandForCustomer(CUSTOMER_B, CUSTOMER_B_CIF));

        LoanApplicationData applicationA = loanApplicationStore
                .findById(customerA.acceptance().loanApplicationId())
                .orElseThrow();
        LoanApplicationData applicationB = loanApplicationStore
                .findById(customerB.acceptance().loanApplicationId())
                .orElseThrow();

        assertThat(customerA.replayed()).isFalse();
        assertThat(customerB.replayed()).isFalse();
        assertThat(applicationA.customerSubject()).isEqualTo(CUSTOMER_A);
        assertThat(applicationA.cifCode()).isEqualTo(CUSTOMER_A_CIF);
        assertThat(applicationB.customerSubject()).isEqualTo(CUSTOMER_B);
        assertThat(applicationB.cifCode()).isEqualTo(CUSTOMER_B_CIF);
        assertThat(loanApplicationStore.count()).isEqualTo(2);
        assertThat(idempotencyRecordStore.count()).isEqualTo(2);
        assertThat(documentCount()).isEqualTo(2);
    }

    /**
     * Verifies that operation type separates two uses of the same client key.
     */
    @Test
    void submit_ShouldNotConflict_WhenSameKeyBelongsToAnotherOperation() {
        RequestFingerprint syntacticallyValidHash = fingerprint.create(command());
        idempotencyRecordStore.insertProcessing(
                processingRecord(
                        logicalKey(
                                CUSTOMER_A,
                                IdempotencyOperationType.CONFIRM_DISBURSEMENT),
                        syntacticallyValidHash));

        SubmitApplicationResult result = submitApplicationUseCase.submit(command());

        assertThat(result.replayed()).isFalse();
        assertThat(idempotencyRecordStore.find(logicalKey())).isPresent();
        assertThat(idempotencyRecordStore.find(logicalKey(
                CUSTOMER_A,
                IdempotencyOperationType.CONFIRM_DISBURSEMENT))).isPresent();
        assertThat(idempotencyRecordStore.count()).isEqualTo(2);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
    }

    /**
     * Verifies that a CIF change cannot redefine an admitted logical request.
     *
     * <p>The verified subject is the principal ID. CIF remains ownership data
     * on the original application but is not part of the logical key or
     * request fingerprint.</p>
     */
    @Test
    void submit_ShouldKeepOriginalOwnership_WhenSameSubjectReplaysWithNewCif() {
        SubmitApplicationResult original = submitApplicationUseCase.submit(command());

        SubmitApplicationResult replay =
                submitApplicationUseCase.submit(commandWithCif("CIF00099"));
        LoanApplicationData stored = loanApplicationStore
                .findById(original.acceptance().loanApplicationId())
                .orElseThrow();

        assertThat(replay.replayed()).isTrue();
        assertThat(replay.acceptance()).isEqualTo(original.acceptance());
        assertThat(stored.customerSubject()).isEqualTo(CUSTOMER_A);
        assertThat(stored.cifCode()).isEqualTo(CUSTOMER_A_CIF);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    private static Stream<Arguments> conflictingCommandCases() {
        return Stream.of(
                Arguments.of("requested amount changes", command(60_000_000L)),
                Arguments.of("term changes", commandWithTerm(36)),
                Arguments.of(
                        "purpose changes",
                        commandWithPurpose("Mua sắm thiết bị gia đình")),
                Arguments.of(
                        "settlement account changes",
                        commandWithAccount("ACC-000002")),
                Arguments.of(
                        "document ID changes",
                        commandWithDocumentId("DMS-OBJ-OTHER")),
                Arguments.of(
                        "document type changes",
                        commandWithDocumentType(
                                LoanDocumentType.OTHER_SUPPORTING_DOCUMENT)));
    }

    private static NewIdempotencyRecord processingRecord(
            LogicalIdempotencyKey key,
            RequestFingerprint requestFingerprint) {
        return new NewIdempotencyRecord(
                key,
                requestFingerprint.hash(),
                requestFingerprint.version(),
                PROCESSING_AT,
                null);
    }

    private int documentCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class);
        return count == null ? 0 : count;
    }
}

