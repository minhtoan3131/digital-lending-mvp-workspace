package com.digitalbank.lending.saga.disbursement.application.service;

import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.APPROVED_AMOUNT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CIF_CODE;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CORRELATION_ID;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CUSTOMER_SUBJECT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.command;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.commandFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementConfirmationInvalidException;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.idempotency.api.DuplicateLogicalIdempotencyRecordException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Protects the order and the branches of the confirmation workflow.
 *
 * <p>The tests need no Spring and no database. The stores and the transaction are mocks. The
 * audit use case is a recording class, so the tests can also make it fail.</p>
 */
class ConfirmDisbursementServiceTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID TRANSACTION_ID =
            UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final Instant NOW = Instant.parse("2026-11-17T10:40:00Z");
    private static final long APPLICATION_VERSION = 3;

    private final IdempotencyRecordStore idempotencyStore = mock(IdempotencyRecordStore.class);
    private final LoanApplicationStore loanApplicationStore = mock(LoanApplicationStore.class);
    private final ConfirmDisbursementTransaction transaction =
            mock(ConfirmDisbursementTransaction.class);
    private final RecordingAuditUseCase audit = new RecordingAuditUseCase();
    private final DisbursementAcceptanceSnapshotCodec codec =
            new DisbursementAcceptanceSnapshotCodec(new ObjectMapper());
    private final ConfirmDisbursementService service = new ConfirmDisbursementService(
            idempotencyStore,
            loanApplicationStore,
            audit,
            new DisbursementTransactionFactory(UUID::randomUUID),
            new ConfirmDisbursementIdempotencyResolver(codec),
            transaction,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void confirm_ShouldReplayStoredResultWithoutReadingApplication_WhenKeyIsCompleted() {
        ConfirmDisbursementCommand command = command(APPLICATION_ID);
        given(idempotencyStore.find(any()))
                .willReturn(Optional.of(completedRecord(command, acceptance())));

        ConfirmDisbursementResult result = service.confirm(command);

        assertThat(result.replayed()).isTrue();
        assertThat(result.acceptance()).isEqualTo(acceptance());
        verifyNoInteractions(loanApplicationStore, transaction);
        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void confirm_ShouldRejectWithoutAudit_WhenKeyWasUsedWithAnotherAmount() {
        ConfirmDisbursementCommand stored = command(APPLICATION_ID);
        ConfirmDisbursementCommand sent =
                command(APPLICATION_ID, IDEMPOTENCY_KEY, APPROVED_AMOUNT + 1);
        given(idempotencyStore.find(any()))
                .willReturn(Optional.of(completedRecord(stored, acceptance())));

        assertThatThrownBy(() -> service.confirm(sent))
                .isInstanceOf(IdempotencyPayloadConflictException.class);

        verifyNoInteractions(loanApplicationStore, transaction);
        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void confirm_ShouldFail_WhenStoredRecordIsStillProcessing() {
        ConfirmDisbursementCommand command = command(APPLICATION_ID);
        ConfirmDisbursementFingerprint fingerprint = ConfirmDisbursementFingerprint.from(command);
        given(idempotencyStore.find(any())).willReturn(Optional.of(processingRecord(fingerprint)));

        assertThatThrownBy(() -> service.confirm(command))
                .isInstanceOf(IdempotencyReplayUnavailableException.class);

        verifyNoInteractions(loanApplicationStore, transaction);
    }

    @Test
    void confirm_ShouldFailWithoutAnyRead_WhenCallerAlreadyHasTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(idempotencyStore, loanApplicationStore, transaction);
    }

    @Test
    void confirm_ShouldReturnNotFoundWithoutAudit_WhenApplicationDoesNotExist() {
        given(idempotencyStore.find(any())).willReturn(Optional.empty());
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(LoanApplicationNotFoundException.class);

        assertThat(audit.commands()).isEmpty();
        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldAuditAndReturnNotFound_WhenApplicationBelongsToAnotherCustomer() {
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        ConfirmDisbursementCommand stranger = strangerCommand();

        assertThatThrownBy(() -> service.confirm(stranger))
                .isInstanceOf(LoanApplicationNotFoundException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                stranger.customerSubject()));
        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldReturnNotFoundNotConflict_WhenStrangerSendsToNotApprovedApplication() {
        givenApplication(application(LoanApplicationStatus.PENDING_EVALUATION, false));

        assertThatThrownBy(() -> service.confirm(strangerCommand()))
                .isInstanceOf(LoanApplicationNotFoundException.class);

        assertThat(audit.commands()).hasSize(1);
        assertThat(audit.commands().get(0).eventType())
                .isEqualTo(SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION);
    }

    @Test
    void confirm_ShouldAuditAndConflict_WhenApplicationIsNotApproved() {
        givenApplication(application(LoanApplicationStatus.PENDING_EVALUATION, false));

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                SecurityAuditReasonCode.APPLICATION_NOT_APPROVED,
                CUSTOMER_SUBJECT));
        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldAuditAndConflict_WhenContractIsNotSigned() {
        givenApplication(application(LoanApplicationStatus.APPROVED, false));

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                SecurityAuditReasonCode.CONTRACT_NOT_SIGNED,
                CUSTOMER_SUBJECT));
        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldAuditTamperingAndReject_WhenAmountIsNotTheApprovedAmount() {
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        ConfirmDisbursementCommand command =
                command(APPLICATION_ID, IDEMPOTENCY_KEY, APPROVED_AMOUNT + 1);

        assertThatThrownBy(() -> service.confirm(command))
                .isInstanceOf(DisbursementConfirmationInvalidException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.APPROVED_AMOUNT_TAMPERING,
                SecurityAuditReasonCode.APPROVED_AMOUNT_MISMATCH,
                CUSTOMER_SUBJECT));
        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldThrowAuditFailureNotBusinessError_WhenAuditCannotBeSaved() {
        givenApplication(application(LoanApplicationStatus.PENDING_EVALUATION, false));
        audit.failWith(new SecurityAuditPersistenceException(new RuntimeException("db down")));

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(SecurityAuditPersistenceException.class);

        verifyNoInteractions(transaction);
    }

    @Test
    void confirm_ShouldRunTransactionWithReadVersionAndNewTicket_WhenRulesAllow() {
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        ConfirmDisbursementResult expected = new ConfirmDisbursementResult(acceptance(), false);
        given(transaction.execute(any(), any(), anyLong(), any(), any())).willReturn(expected);

        ConfirmDisbursementResult result = service.confirm(command(APPLICATION_ID));

        ArgumentCaptor<DisbursementTransaction> ticket =
                ArgumentCaptor.forClass(DisbursementTransaction.class);
        verify(transaction).execute(
                any(), any(), eq(APPLICATION_VERSION), ticket.capture(), eq(NOW));
        assertThat(result).isSameAs(expected);
        assertThat(ticket.getValue().loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(ticket.getValue().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(ticket.getValue().createdAt()).isEqualTo(NOW);
        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void confirm_ShouldReplayWinnerResult_WhenAnotherRequestWithSameKeyWonTheRace() {
        ConfirmDisbursementCommand command = command(APPLICATION_ID);
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        given(idempotencyStore.find(any())).willReturn(
                Optional.empty(),
                Optional.of(completedRecord(command, acceptance())));
        given(transaction.execute(any(), any(), anyLong(), any(), any()))
                .willThrow(new DuplicateLogicalIdempotencyRecordException(new RuntimeException()));

        ConfirmDisbursementResult result = service.confirm(command);

        assertThat(result.replayed()).isTrue();
        assertThat(result.acceptance()).isEqualTo(acceptance());
        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void confirm_ShouldFail_WhenWinnerRecordCannotBeLoadedAfterRaceLoss() {
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        given(idempotencyStore.find(any())).willReturn(Optional.empty());
        given(transaction.execute(any(), any(), anyLong(), any(), any()))
                .willThrow(new DuplicateLogicalIdempotencyRecordException(new RuntimeException()));

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(IdempotencyReplayUnavailableException.class);
    }

    @Test
    void confirm_ShouldConflictWithoutAudit_WhenAnotherKeyAlreadyCreatedTheTicket() {
        givenApplication(application(LoanApplicationStatus.APPROVED, true));
        given(transaction.execute(any(), any(), anyLong(), any(), any()))
                .willThrow(new DuplicateDisbursementTransactionException(new RuntimeException()));

        assertThatThrownBy(() -> service.confirm(command(APPLICATION_ID)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(audit.commands()).isEmpty();
    }

    private void givenApplication(LoanApplicationData application) {
        given(idempotencyStore.find(any())).willReturn(Optional.empty());
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.of(application));
    }

    private static ConfirmDisbursementCommand strangerCommand() {
        return commandFor(
                APPLICATION_ID, "customer-user-999", "CIF999999", IDEMPOTENCY_KEY, APPROVED_AMOUNT);
    }

    private static DisbursementAcceptance acceptance() {
        return new DisbursementAcceptance(
                APPLICATION_ID, TRANSACTION_ID, LoanApplicationStatus.DISBURSING, NOW);
    }

    private static LoanApplicationData application(
            LoanApplicationStatus status,
            boolean contractSigned) {
        Long approvedAmount = status == LoanApplicationStatus.APPROVED ? APPROVED_AMOUNT : null;
        return new LoanApplicationData(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                "CONSUMER_CASH_LOAN_V1",
                APPROVED_AMOUNT,
                approvedAmount,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                contractSigned,
                contractSigned ? "1.0" : null,
                contractSigned ? NOW : null,
                NOW,
                APPLICATION_VERSION,
                NOW,
                NOW,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-1", LoanDocumentType.INCOME_PROOF, NOW)));
    }

    private IdempotencyRecordData completedRecord(
            ConfirmDisbursementCommand command,
            DisbursementAcceptance acceptance) {
        ConfirmDisbursementFingerprint fingerprint = ConfirmDisbursementFingerprint.from(command);
        IdempotencyCompletion completion = codec.toCompletion(acceptance);
        return new IdempotencyRecordData(
                UUID.randomUUID(),
                logicalKey(),
                fingerprint.hash(),
                fingerprint.version(),
                IdempotencyProcessingStatus.COMPLETED,
                completion.resourceType(),
                completion.resourceId(),
                completion.responseSnapshot(),
                completion.snapshotSchemaVersion(),
                null,
                1,
                NOW,
                NOW);
    }

    private static IdempotencyRecordData processingRecord(
            ConfirmDisbursementFingerprint fingerprint) {
        return new IdempotencyRecordData(
                UUID.randomUUID(),
                logicalKey(),
                fingerprint.hash(),
                fingerprint.version(),
                IdempotencyProcessingStatus.PROCESSING,
                null,
                null,
                null,
                null,
                null,
                0,
                NOW,
                NOW);
    }

    private static LogicalIdempotencyKey logicalKey() {
        return new LogicalIdempotencyKey(
                CUSTOMER_SUBJECT, IdempotencyOperationType.CONFIRM_DISBURSEMENT, IDEMPOTENCY_KEY);
    }

    private static RecordSecurityAuditEventCommand expectedAudit(
            SecurityAuditEventType eventType,
            SecurityAuditReasonCode reasonCode,
            String principalId) {
        return new RecordSecurityAuditEventCommand(
                eventType,
                SecurityAuditPrincipalType.CUSTOMER,
                principalId,
                SecurityAuditAction.CONFIRM_DISBURSEMENT,
                SecurityAuditResourceType.LOAN_APPLICATION,
                APPLICATION_ID,
                SecurityAuditOutcome.REJECTED,
                reasonCode,
                CORRELATION_ID);
    }

    /**
     * Records audit commands. It can also be told to fail, like a broken audit database.
     */
    private static final class RecordingAuditUseCase implements RecordSecurityAuditEventUseCase {

        private final List<RecordSecurityAuditEventCommand> commands = new ArrayList<>();
        private RuntimeException failure;

        void failWith(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void record(RecordSecurityAuditEventCommand command) {
            if (failure != null) {
                throw failure;
            }
            commands.add(command);
        }

        List<RecordSecurityAuditEventCommand> commands() {
            return List.copyOf(commands);
        }
    }
}
