package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRequestInProgressException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import java.util.List;
import java.util.UUID;

import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Tests W2 submit decisions and atomic durable state with real PostgreSQL.
 *
 * <p>The assertions focus on observable results and stored state. They do not
 * verify an internal call order.</p>
 */
class SubmitApplicationUseCaseIT extends AbstractSagaSpringBootIT {

    private static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private SubmitApplicationFingerprint fingerprint;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Autowired
    private UnderwritingExecutionStore underwritingExecutionStore;


    @Test
    void submit_ShouldCommitApplicationDocumentsAndSnapshot_WhenRequestIsNew() {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());

        assertThat(result.replayed()).isFalse();
        assertThat(result.acceptance().applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);
        assertThat(loanApplicationStore.findById(
                result.acceptance().loanApplicationId()
        )).isPresent();
        assertThat(loanApplicationStore.count()).isEqualTo(1);

        IdempotencyRecordData record = idempotencyRecordStore
                .find(logicalKey())
                .orElseThrow();
        assertThat(record.processingStatus())
                .isEqualTo(IdempotencyProcessingStatus.COMPLETED);
        assertThat(record.resourceId())
                .isEqualTo(result.acceptance().loanApplicationId());
        assertThat(record.responseSnapshot())
                .contains("SUBMIT_APPLICATION_ACCEPTED");
        assertThat(record.snapshotSchemaVersion()).isEqualTo(1);

        Integer documentCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class
        );
        assertThat(documentCount).isEqualTo(1);


        UnderwritingExecution execution = underwritingExecutionStore
                .findByLoanApplicationId(result.acceptance().loanApplicationId())
                .orElseThrow();
        assertThat(execution.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.READY);
        assertThat(execution.currentStep()).isEqualTo(UnderwritingStep.AML);

    }

    @Test
    void submit_ShouldReplayStableAcceptance_WhenKeyAndPayloadAreTheSame() {
        SubmitApplicationResult original = submitApplicationUseCase.submit(command());
        SubmitApplicationResult replay = submitApplicationUseCase.submit(command());

        assertThat(original.replayed()).isFalse();
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.acceptance()).isEqualTo(original.acceptance());
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);

        assertThat(underwritingExecutionStore.count()).isEqualTo(1);

    }

    @Test
    void submit_ShouldRejectPayloadConflict_WhenKeyIsReusedWithDifferentAmount() {
        SubmitApplicationResult original = submitApplicationUseCase.submit(command());

        assertThatThrownBy(() -> submitApplicationUseCase.submit(
                command(60_000_000L)
        )).isInstanceOf(IdempotencyPayloadConflictException.class);

        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);
        assertThat(loanApplicationStore.findById(
                original.acceptance().loanApplicationId()
        )).isPresent();
    }

    @Test
    void submit_ShouldReportInProgress_WhenProcessingRecordAlreadyExists() {
        SubmitApplicationCommand command = command();
        RequestFingerprint requestFingerprint = fingerprint.create(command);
        idempotencyRecordStore.insertProcessing(
                new NewIdempotencyRecord(
                        logicalKey(),
                        requestFingerprint.hash(),
                        requestFingerprint.version(),
                        java.time.Instant.parse("2026-07-26T00:00:00Z"),
                        null
                )
        );

        assertThatThrownBy(() -> submitApplicationUseCase.submit(command))
                .isInstanceOf(IdempotencyRequestInProgressException.class);

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isZero();

        assertThat(underwritingExecutionStore.count()).isZero();

    }

    private int documentCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class
        );
        return count == null ? 0 : count;
    }

    private static SubmitApplicationCommand command() {
        return command(50_000_000L);
    }

    private static SubmitApplicationCommand command(long amount) {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                IDEMPOTENCY_KEY,
                "CONSUMER_CASH_LOAN_V1",
                amount,
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF
                ))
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
