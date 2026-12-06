package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementPreparation;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementUnknownReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisburseThroughCorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.disbursement.application.port.out.RefundDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.domain.CoreStatusPollInterval;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewDeadline;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the order and results of fee collection, core calls and fee refunds without a database.
 */
class DisbursementOrchestrationServiceTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID TICKET_ID =
            UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final Instant CREATED_AT = Instant.parse("2026-11-20T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-20T10:00:05Z");
    private static final DisbursementFee FEE = new DisbursementFee(100_000L, "VND");
    private static final CoreStatusPollInterval POLL_INTERVAL =
            new CoreStatusPollInterval(Duration.ofSeconds(5));
    private static final UUID CORE_TRACE_NO =
            UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final UUID REFUND_OPERATION_ID =
            UUID.fromString("66666666-6666-4666-8666-666666666666");
    private static final PreparedCoreDisbursement PREPARED = new PreparedCoreDisbursement() { };
    private static final OperatorReviewDeadline DEADLINE =
            new OperatorReviewDeadline(Duration.ofMinutes(30));
    /** The first moment when automatic work on a ticket created at CREATED_AT has expired. */
    private static final Instant LATE = CREATED_AT.plus(Duration.ofMinutes(30));

    private final LoanApplicationStore loanApplicationStore = mock(LoanApplicationStore.class);
    private final CollectDisbursementFeePort feePort = mock(CollectDisbursementFeePort.class);
    private final RefundDisbursementFeePort refundPort = mock(RefundDisbursementFeePort.class);
    private final DisburseThroughCorePort corePort = mock(DisburseThroughCorePort.class);
    private final CheckCoreStatusPort coreStatusPort = mock(CheckCoreStatusPort.class);
    private final DisbursementExecutionTransaction transaction =
            mock(DisbursementExecutionTransaction.class);
    private final DisbursementOrchestrationService service = serviceAt(NOW);
    private final DisbursementOrchestrationService lateService = serviceAt(LATE);

    @Test
    void execute_ShouldFailWithoutAnyRead_WhenCallerAlreadyHasTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.execute(claimedTicket()))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(loanApplicationStore, feePort, corePort, transaction);
    }

    @Test
    void execute_ShouldFailBeforeMark_WhenCallerAlreadyHasTransactionForCoreStep() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.execute(feeCollectedTicket()))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(loanApplicationStore, feePort, corePort, transaction);
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {"COMPLETED", "FAILED"})
    void execute_ShouldThrowWithoutAnyCall_WhenStatusHasNoStep(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> service.execute(ticketWithStatus(status)))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(
                loanApplicationStore, feePort, corePort, coreStatusPort, transaction);
    }

    @Test
    void execute_ShouldNotCallFee_WhenApplicationDoesNotExist() {
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.empty());

        service.execute(claimedTicket());

        verifyNoInteractions(feePort, transaction);
    }

    @ParameterizedTest
    @EnumSource(
            value = LoanApplicationStatus.class,
            names = "DISBURSING",
            mode = EnumSource.Mode.EXCLUDE)
    void execute_ShouldNotCallFee_WhenApplicationIsNotDisbursing(LoanApplicationStatus status) {
        given(loanApplicationStore.findById(APPLICATION_ID))
                .willReturn(Optional.of(application(status)));

        service.execute(claimedTicket());

        verifyNoInteractions(feePort, transaction);
    }

    @Test
    void execute_ShouldSendTicketValuesToFee_WhenApplicationIsDisbursing() {
        givenDisbursingApplication();
        given(feePort.collect(any())).willReturn(new FeeCollectionResult.Declined());

        service.execute(claimedTicket());

        ArgumentCaptor<FeeCollectionRequest> captor =
                ArgumentCaptor.forClass(FeeCollectionRequest.class);
        verify(feePort).collect(captor.capture());
        FeeCollectionRequest request = captor.getValue();
        assertThat(request.feeOperationId()).isEqualTo(FEE_OPERATION_ID);
        assertThat(request.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(request.debitAccountRef()).isEqualTo("ACC-000001");
        assertThat(request.fee()).isEqualTo(FEE);
        assertThat(request.correlationId()).isEqualTo(CORRELATION_ID);
    }

    @Test
    void execute_ShouldRecordFeeReference_WhenFeeIsCollected() {
        givenDisbursingApplication();
        given(feePort.collect(any())).willReturn(new FeeCollectionResult.Collected("FEE-TXN-1"));
        DisbursementTransaction ticket = claimedTicket();

        service.execute(ticket);

        verify(transaction).recordFeeCollected(ticket, "FEE-TXN-1", NOW);
        verifyNoMoreInteractions(transaction);
    }

    @Test
    void execute_ShouldFailTicketAndApplication_WhenFeeIsDeclined() {
        LoanApplicationData application = givenDisbursingApplication();
        given(feePort.collect(any())).willReturn(new FeeCollectionResult.Declined());
        DisbursementTransaction ticket = claimedTicket();

        service.execute(ticket);

        verify(transaction).recordFeeDeclined(ticket, application, NOW);
        verifyNoMoreInteractions(transaction);
    }

    @ParameterizedTest
    @EnumSource(FeeCollectionRetryReason.class)
    void execute_ShouldSaveNothing_WhenFeeAsksForRetry(FeeCollectionRetryReason reason) {
        givenDisbursingApplication();
        given(feePort.collect(any())).willReturn(new FeeCollectionResult.Retryable(reason));

        service.execute(claimedTicket());

        verifyNoInteractions(transaction);
    }

    @Test
    void execute_ShouldPassStaleException_WhenSaveIsRejected() {
        givenDisbursingApplication();
        given(feePort.collect(any())).willReturn(new FeeCollectionResult.Collected("FEE-TXN-1"));
        willThrow(new StaleDisbursementTransactionException())
                .given(transaction).recordFeeCollected(any(), any(), any());

        assertThatThrownBy(() -> service.execute(claimedTicket()))
                .isInstanceOf(StaleDisbursementTransactionException.class);
    }

    @Test
    void execute_ShouldNotPrepareCore_WhenApplicationDoesNotExistForCoreStep() {
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.empty());

        service.execute(feeCollectedTicket());

        verifyNoInteractions(corePort, transaction);
    }

    @ParameterizedTest
    @EnumSource(
            value = LoanApplicationStatus.class,
            names = "DISBURSING",
            mode = EnumSource.Mode.EXCLUDE)
    void execute_ShouldNotPrepareCore_WhenApplicationIsNotDisbursing(
            LoanApplicationStatus status) {
        given(loanApplicationStore.findById(APPLICATION_ID))
                .willReturn(Optional.of(application(status)));

        service.execute(feeCollectedTicket());

        verifyNoInteractions(corePort, transaction);
    }

    @Test
    void execute_ShouldSaveNothingAndSendNothing_WhenCoreIsUnavailable() {
        givenDisbursingApplication();
        given(corePort.prepare()).willReturn(new CoreDisbursementPreparation.Unavailable());

        service.execute(feeCollectedTicket());

        verify(corePort, never()).send(any(), any());
        verifyNoInteractions(transaction);
    }

    /**
     * The order is the promise: token, then the committed mark, then the send, then the save.
     */
    @Test
    void execute_ShouldSaveBookedResult_WhenCoreBooksTheTransfer() {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket = feeCollectedTicket();
        DisbursementTransaction dispatched =
                ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING);
        givenCoreReady();
        given(transaction.recordCoreDispatching(ticket, NOW)).willReturn(dispatched);
        given(corePort.send(eq(PREPARED), any()))
                .willReturn(new CoreDisbursementResult.Booked("CORE-1"));

        service.execute(ticket);

        InOrder inOrder = inOrder(corePort, transaction);
        inOrder.verify(corePort).prepare();
        inOrder.verify(transaction).recordCoreDispatching(ticket, NOW);
        inOrder.verify(corePort).send(eq(PREPARED), any());
        inOrder.verify(transaction).recordCoreBooked(dispatched, "CORE-1", application, NOW);
        verifyNoMoreInteractions(transaction);
    }

    @Test
    void execute_ShouldSendApprovedAmountAndSavedTransferId_WhenCoreStepRuns() {
        given(loanApplicationStore.findById(APPLICATION_ID))
                .willReturn(Optional.of(
                        application(LoanApplicationStatus.DISBURSING, 40_000_000L)));
        DisbursementTransaction ticket = feeCollectedTicket();
        givenCoreReady();
        given(transaction.recordCoreDispatching(ticket, NOW))
                .willReturn(ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING));
        given(corePort.send(eq(PREPARED), any()))
                .willReturn(new CoreDisbursementResult.Unknown(
                        CoreDisbursementUnknownReason.TIMEOUT));

        service.execute(ticket);

        verify(corePort).send(PREPARED, new CoreDisbursementRequest(
                CORE_TRACE_NO, "ACC-000001", 40_000_000L, CORRELATION_ID));
    }

    @ParameterizedTest
    @EnumSource(CoreDisbursementUnknownReason.class)
    void execute_ShouldSaveUnknownResult_WhenCoreResultIsUnknown(
            CoreDisbursementUnknownReason reason) {
        givenDisbursingApplication();
        DisbursementTransaction ticket = feeCollectedTicket();
        DisbursementTransaction dispatched =
                ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING);
        givenCoreReady();
        given(transaction.recordCoreDispatching(ticket, NOW)).willReturn(dispatched);
        given(corePort.send(eq(PREPARED), any()))
                .willReturn(new CoreDisbursementResult.Unknown(reason));

        service.execute(ticket);

        verify(transaction).recordCoreOutcomeUnknown(dispatched, NOW.plusSeconds(5), NOW);
        verify(transaction, never()).recordCoreBooked(any(), any(), any(), any());
    }

    @Test
    void execute_ShouldNotSend_WhenMarkIsStale() {
        givenDisbursingApplication();
        givenCoreReady();
        given(transaction.recordCoreDispatching(any(), any()))
                .willThrow(new StaleDisbursementTransactionException());

        assertThatThrownBy(() -> service.execute(feeCollectedTicket()))
                .isInstanceOf(StaleDisbursementTransactionException.class);

        verify(corePort, never()).send(any(), any());
    }

    /**
     * The money has moved, so a stale save must not stop the worker or ask for another send.
     */
    @Test
    void execute_ShouldNotThrow_WhenBookedResultIsStale() {
        givenDisbursingApplication();
        DisbursementTransaction ticket = feeCollectedTicket();
        givenCoreReady();
        given(transaction.recordCoreDispatching(ticket, NOW))
                .willReturn(ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING));
        given(corePort.send(eq(PREPARED), any()))
                .willReturn(new CoreDisbursementResult.Booked("CORE-1"));
        willThrow(new StaleDisbursementTransactionException())
                .given(transaction).recordCoreBooked(any(), any(), any(), any());

        service.execute(ticket);

        verify(corePort, times(1)).send(any(), any());
        verify(transaction, never()).recordCoreOutcomeUnknown(any(), any(), any());
    }

    @ParameterizedTest
    @EnumSource(
            value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void execute_ShouldFailWithoutAnyRead_WhenCallerHasTransactionForStatusCheck(
            DisbursementExecutionStatus status) {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.execute(ticketWithStatus(status)))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(loanApplicationStore, corePort, coreStatusPort, transaction);
    }

    @ParameterizedTest
    @EnumSource(
            value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void execute_ShouldSaveBookedResultAndNeverSend_WhenStatusCheckFindsTransfer(
            DisbursementExecutionStatus status) {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket = ticketWithStatus(status);
        given(coreStatusPort.check(any()))
                .willReturn(new CoreDisbursementResult.Booked("CORE-1"));

        service.execute(ticket);

        verify(coreStatusPort).check(new CoreStatusRequest(CORE_TRACE_NO, CORRELATION_ID));
        verify(transaction).recordCoreBooked(ticket, "CORE-1", application, NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort);
    }

    @ParameterizedTest
    @MethodSource("coreStatusesWithEveryUnknownReason")
    void execute_ShouldSaveUnknownAndNeverSend_WhenStatusCheckHasNoBookedAnswer(
            DisbursementExecutionStatus status,
            CoreDisbursementUnknownReason reason) {
        givenDisbursingApplication();
        DisbursementTransaction ticket = ticketWithStatus(status);
        given(coreStatusPort.check(any()))
                .willReturn(new CoreDisbursementResult.Unknown(reason));

        service.execute(ticket);

        verify(transaction).recordCoreOutcomeUnknown(ticket, NOW.plusSeconds(5), NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort);
    }

    @Test
    void execute_ShouldNotAskCore_WhenApplicationDoesNotExistForStatusCheck() {
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.empty());

        service.execute(ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN));

        verifyNoInteractions(corePort, coreStatusPort, transaction);
    }

    @ParameterizedTest
    @EnumSource(
            value = LoanApplicationStatus.class,
            names = "DISBURSING",
            mode = EnumSource.Mode.EXCLUDE)
    void execute_ShouldNotAskCore_WhenApplicationIsNotDisbursing(LoanApplicationStatus status) {
        given(loanApplicationStore.findById(APPLICATION_ID))
                .willReturn(Optional.of(application(status)));

        service.execute(ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN));

        verifyNoInteractions(corePort, coreStatusPort, transaction);
    }

    @Test
    void execute_ShouldNotThrow_WhenStatusCheckBookedResultIsStale() {
        givenDisbursingApplication();
        given(coreStatusPort.check(any()))
                .willReturn(new CoreDisbursementResult.Booked("CORE-1"));
        willThrow(new StaleDisbursementTransactionException())
                .given(transaction).recordCoreBooked(any(), any(), any(), any());

        service.execute(ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN));

        verify(transaction, never()).recordCoreOutcomeUnknown(any(), any(), any());
        verifyNoInteractions(corePort);
    }

    @Test
    void execute_ShouldSaveRejectionWithDispatchedTicket_WhenCoreRefusesTheOrder() {
        givenDisbursingApplication();
        givenCoreReady();
        DisbursementTransaction ticket = feeCollectedTicket();
        DisbursementTransaction dispatched =
                ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING);
        given(transaction.recordCoreDispatching(ticket, NOW)).willReturn(dispatched);
        given(corePort.send(eq(PREPARED), any()))
                .willReturn(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));

        service.execute(ticket);

        InOrder order = inOrder(transaction, corePort);
        order.verify(transaction).recordCoreDispatching(ticket, NOW);
        order.verify(corePort).send(eq(PREPARED), any());
        order.verify(transaction).recordCoreRejected(dispatched, "ACCOUNT_CLOSED", NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, refundPort, coreStatusPort);
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void execute_ShouldSaveRejectionWithoutResending_WhenStatusCheckFindsRejection(
            DisbursementExecutionStatus status) {
        givenDisbursingApplication();
        DisbursementTransaction ticket = ticketWithStatus(status);
        given(coreStatusPort.check(any()))
                .willReturn(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));

        service.execute(ticket);

        verify(coreStatusPort).check(new CoreStatusRequest(CORE_TRACE_NO, CORRELATION_ID));
        verify(transaction).recordCoreRejected(ticket, "ACCOUNT_CLOSED", NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, refundPort, corePort);
    }

    @Test
    void execute_ShouldPassStaleException_WhenRejectionCannotBeSaved() {
        givenDisbursingApplication();
        given(coreStatusPort.check(any()))
                .willReturn(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));
        willThrow(new StaleDisbursementTransactionException())
                .given(transaction).recordCoreRejected(any(), any(), any());

        assertThatThrownBy(() -> service.execute(
                ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN)))
                .isInstanceOf(StaleDisbursementTransactionException.class);

        verifyNoInteractions(corePort, refundPort);
    }

    @Test
    void execute_ShouldNotRefund_WhenCallerHasATransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.execute(
                    ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING)))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(loanApplicationStore, refundPort, transaction);
    }

    @Test
    void execute_ShouldNotRefund_WhenApplicationIsMissingOrNotDisbursing() {
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(
                Optional.empty(), Optional.of(application(LoanApplicationStatus.DISBURSED)));
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);

        service.execute(ticket);
        service.execute(ticket);

        verifyNoInteractions(feePort, corePort, coreStatusPort, refundPort, transaction);
    }

    @Test
    void execute_ShouldRefundWithSavedIdsAndThenSaveConfirmedResult() {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        FeeRefundRequest request = new FeeRefundRequest(
                REFUND_OPERATION_ID, FEE_OPERATION_ID, APPLICATION_ID, FEE, CORRELATION_ID);
        given(refundPort.refund(request)).willReturn(new FeeRefundResult.Refunded("REFUND-1"));

        service.execute(ticket);

        InOrder order = inOrder(refundPort, transaction);
        order.verify(refundPort).refund(request);
        order.verify(transaction).recordFeeRefunded(ticket, "REFUND-1", application, NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort, coreStatusPort);
    }

    @ParameterizedTest
    @EnumSource(FeeRefundRetryReason.class)
    void execute_ShouldSaveNothing_WhenRefundIsUnconfirmed(FeeRefundRetryReason reason) {
        givenDisbursingApplication();
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.Retryable(reason));

        service.execute(ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING));

        verify(refundPort).refund(any());
        verifyNoInteractions(transaction, feePort, corePort, coreStatusPort);
    }

    @Test
    void execute_ShouldReturnNormally_WhenRefundSucceedsButClaimIsStale() {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.Refunded("REFUND-1"));
        willThrow(new StaleDisbursementTransactionException()).given(transaction)
                .recordFeeRefunded(ticket, "REFUND-1", application, NOW);

        service.execute(ticket);

        verify(transaction).recordFeeRefunded(ticket, "REFUND-1", application, NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort, coreStatusPort);
    }

    /**
     * After the deadline, an unknown core result stops automatic work. The ticket is not failed,
     * the transfer is not sent again and no fee is refunded.
     */
    @ParameterizedTest
    @EnumSource(CoreDisbursementUnknownReason.class)
    void execute_ShouldWaitForOperator_WhenCoreStaysUnknownPastDeadline(
            CoreDisbursementUnknownReason reason) {
        givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);
        given(coreStatusPort.check(any())).willReturn(new CoreDisbursementResult.Unknown(reason));

        lateService.execute(ticket);

        verify(coreStatusPort).check(new CoreStatusRequest(CORE_TRACE_NO, CORRELATION_ID));
        verify(transaction).recordOperatorReview(
                ticket, OperatorReviewReason.CORE_OUTCOME_UNRESOLVED, LATE);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort, refundPort);
    }

    /** A transfer whose outcome was never checked gets a status check before work can stop. */
    @Test
    void execute_ShouldScheduleCheck_WhenDispatchedTransferIsUnknownPastDeadline() {
        givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.CORE_DISBURSING);
        given(coreStatusPort.check(any())).willReturn(
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.NOT_FOUND));

        lateService.execute(ticket);

        verify(transaction).recordCoreOutcomeUnknown(ticket, LATE.plusSeconds(5), LATE);
        verifyNoMoreInteractions(transaction);
    }

    /** The deadline stops only unclear results. A clear answer is still saved. */
    @Test
    void execute_ShouldSaveBookedResult_WhenStatusCheckFindsTransferPastDeadline() {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);
        given(coreStatusPort.check(any())).willReturn(new CoreDisbursementResult.Booked("CORE-1"));

        lateService.execute(ticket);

        verify(transaction).recordCoreBooked(ticket, "CORE-1", application, LATE);
        verifyNoMoreInteractions(transaction);
    }

    @ParameterizedTest
    @EnumSource(FeeRefundRetryReason.class)
    void execute_ShouldWaitForOperator_WhenRefundStaysUnconfirmedPastDeadline(
            FeeRefundRetryReason reason) {
        givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.Retryable(reason));

        lateService.execute(ticket);

        verify(transaction).recordOperatorReview(
                ticket, OperatorReviewReason.FEE_REFUND_UNCONFIRMED, LATE);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort, coreStatusPort);
    }

    @Test
    void execute_ShouldSaveRefund_WhenRefundIsConfirmedPastDeadline() {
        LoanApplicationData application = givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.Refunded("REFUND-1"));

        lateService.execute(ticket);

        verify(transaction).recordFeeRefunded(ticket, "REFUND-1", application, LATE);
        verifyNoMoreInteractions(transaction);
    }

    /**
     * A refund request that the fee service refuses cannot succeed on a retry, so the ticket
     * waits for an operator before the deadline.
     */
    @Test
    void execute_ShouldWaitForOperatorAtOnce_WhenFeeServiceRefusesRefundRequest() {
        givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.RequestRejected());

        service.execute(ticket);

        verify(transaction).recordOperatorReview(
                ticket, OperatorReviewReason.FEE_REFUND_REQUEST_REJECTED, NOW);
        verifyNoMoreInteractions(transaction);
        verifyNoInteractions(feePort, corePort, coreStatusPort);
    }

    @Test
    void execute_ShouldPassStaleException_WhenOperatorReviewCannotBeSaved() {
        givenDisbursingApplication();
        DisbursementTransaction ticket =
                ticketWithStatus(DisbursementExecutionStatus.FEE_REFUNDING);
        given(refundPort.refund(any())).willReturn(new FeeRefundResult.RequestRejected());
        willThrow(new StaleDisbursementTransactionException()).given(transaction)
                .recordOperatorReview(
                        ticket, OperatorReviewReason.FEE_REFUND_REQUEST_REJECTED, NOW);

        assertThatThrownBy(() -> service.execute(ticket))
                .isInstanceOf(StaleDisbursementTransactionException.class);
    }

    private DisbursementOrchestrationService serviceAt(Instant now) {
        return new DisbursementOrchestrationService(
                loanApplicationStore,
                feePort,
                refundPort,
                FEE,
                corePort,
                coreStatusPort,
                POLL_INTERVAL,
                DEADLINE,
                transaction,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private static Stream<Arguments> coreStatusesWithEveryUnknownReason() {
        return Stream.of(
                        DisbursementExecutionStatus.CORE_DISBURSING,
                        DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN)
                .flatMap(status -> Arrays.stream(CoreDisbursementUnknownReason.values())
                        .map(reason -> Arguments.of(status, reason)));
    }

    private LoanApplicationData givenDisbursingApplication() {
        LoanApplicationData application = application(LoanApplicationStatus.DISBURSING);
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.of(application));
        return application;
    }

    private void givenCoreReady() {
        given(corePort.prepare()).willReturn(new CoreDisbursementPreparation.Ready(PREPARED));
    }

    private static DisbursementTransaction claimedTicket() {
        return new DisbursementTransaction(
                TICKET_ID,
                APPLICATION_ID,
                DisbursementExecutionStatus.INIT,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                "worker-a",
                NOW.plusSeconds(15),
                1,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                1,
                CREATED_AT,
                CREATED_AT);
    }

    private static DisbursementTransaction feeCollectedTicket() {
        return ticketWithStatus(DisbursementExecutionStatus.FEE_COLLECTED);
    }

    private static DisbursementTransaction ticketWithStatus(DisbursementExecutionStatus status) {
        boolean finished = status == DisbursementExecutionStatus.FAILED
                || status == DisbursementExecutionStatus.COMPLETED;
        boolean failed = status == DisbursementExecutionStatus.FAILED;
        boolean unknown = status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN;
        boolean refunding = status == DisbursementExecutionStatus.FEE_REFUNDING;
        boolean coreStarted = status == DisbursementExecutionStatus.CORE_DISBURSING
                || unknown || refunding
                || status == DisbursementExecutionStatus.COMPLETED;

        return new DisbursementTransaction(
                TICKET_ID,
                APPLICATION_ID,
                status,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                finished ? null : "worker-a",
                finished ? null : NOW.plusSeconds(15),
                1,
                unknown ? NOW : null,
                failed ? null : "FEE-TXN-1",
                coreStarted ? CORE_TRACE_NO : null,
                status == DisbursementExecutionStatus.COMPLETED ? "CORE-1" : null,
                refunding ? "ACCOUNT_CLOSED" : null,
                refunding ? REFUND_OPERATION_ID : null,
                null,
                failed ? DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE : null,
                null,
                null,
                2,
                CREATED_AT,
                CREATED_AT);
    }

    private static LoanApplicationData application(LoanApplicationStatus status) {
        boolean hasApprovedAmount = status != LoanApplicationStatus.PENDING_EVALUATION
                && status != LoanApplicationStatus.MANUAL_REVIEW
                && status != LoanApplicationStatus.REJECTED;

        return application(status, hasApprovedAmount ? 50_000_000L : null);
    }

    private static LoanApplicationData application(
            LoanApplicationStatus status,
            Long approvedAmount) {
        return new LoanApplicationData(
                APPLICATION_ID,
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                approvedAmount,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                true,
                "1.0",
                CREATED_AT,
                CREATED_AT,
                3,
                CREATED_AT,
                CREATED_AT,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-" + APPLICATION_ID,
                        LoanDocumentType.INCOME_PROOF,
                        CREATED_AT)));
    }
}
