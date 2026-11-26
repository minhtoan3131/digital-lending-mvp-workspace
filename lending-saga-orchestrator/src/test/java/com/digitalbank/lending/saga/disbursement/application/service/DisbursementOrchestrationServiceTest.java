package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Protects the order and the branches of fee collection. The tests need no Spring and no
 * database. The stores, the transaction and the fee port are mocks.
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

    private final LoanApplicationStore loanApplicationStore = mock(LoanApplicationStore.class);
    private final CollectDisbursementFeePort feePort = mock(CollectDisbursementFeePort.class);
    private final DisbursementExecutionTransaction transaction =
            mock(DisbursementExecutionTransaction.class);
    private final DisbursementOrchestrationService service = new DisbursementOrchestrationService(
            loanApplicationStore,
            feePort,
            FEE,
            transaction,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void execute_ShouldFailWithoutAnyRead_WhenCallerAlreadyHasTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.execute(claimedTicket()))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }

        verifyNoInteractions(loanApplicationStore, feePort, transaction);
    }

    /**
     * Only a status with a step may run. Any other status stops before any read or call.
     */
    @Test
    void execute_ShouldThrowWithoutAnyCall_WhenStatusHasNoStep() {
        assertThatThrownBy(() -> service.execute(feeCollectedTicket()))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(loanApplicationStore, feePort, transaction);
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

    private LoanApplicationData givenDisbursingApplication() {
        LoanApplicationData application = application(LoanApplicationStatus.DISBURSING);
        given(loanApplicationStore.findById(APPLICATION_ID)).willReturn(Optional.of(application));
        return application;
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
                1,
                CREATED_AT,
                CREATED_AT);
    }

    private static DisbursementTransaction feeCollectedTicket() {
        return new DisbursementTransaction(
                TICKET_ID,
                APPLICATION_ID,
                DisbursementExecutionStatus.FEE_COLLECTED,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                "worker-a",
                NOW.plusSeconds(15),
                1,
                "FEE-TXN-1",
                null,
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

        return new LoanApplicationData(
                APPLICATION_ID,
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                hasApprovedAmount ? 50_000_000L : null,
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
