package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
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
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.disbursement.application.port.out.RefundDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.domain.CoreStatusPollInterval;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewDeadline;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;

/**
 * Checks fee collection, the core transfer and refund on a real database with fake providers.
 * The tests run outside a test transaction, so they see the real saved results.
 *
 * <p>The test clock moves only inside a fake call, to show a lease that ends during the call.</p>
 */
@Import(DisbursementExecutionIT.FeeTestConfiguration.class)
class DisbursementExecutionIT extends AbstractSagaSpringBootIT {

    private static final String WORKER = "worker-a";
    private static final Duration LEASE = Duration.ofSeconds(15);
    private static final DisbursementFee FEE = new DisbursementFee(100_000L, "VND");
    private static final CoreStatusPollInterval POLL_INTERVAL =
            new CoreStatusPollInterval(Duration.ofSeconds(5));
    private static final TestClock CLOCK = new TestClock();

    @Autowired
    private ConfirmDisbursementUseCase confirmUseCase;

    @Autowired
    private ClaimDisbursementTransactionUseCase claimUseCase;

    @Autowired
    private ExecuteDisbursementUseCase executeUseCase;

    @Autowired
    private FakeCollectDisbursementFeePort feePort;

    @Autowired
    private FakeRefundDisbursementFeePort refundPort;

    @Autowired
    private FakeDisburseThroughCorePort corePort;

    @Autowired
    private FakeCheckCoreStatusPort statusPort;

    @BeforeEach
    void resetFakes() {
        feePort.reset();
        refundPort.reset();
        corePort.reset();
        statusPort.reset();
    }

    @Test
    void execute_ShouldSaveFeeReference_WhenFeeIsCollected() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Collected("FEE-TXN-0001");

        executeUseCase.execute(ticket);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("FEE_COLLECTED");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
        assertThat(feePort.requests).hasSize(1);
        FeeCollectionRequest request = feePort.requests.get(0);
        assertThat(request.feeOperationId()).isEqualTo(ticket.feeOperationId());
        assertThat(request.loanApplicationId()).isEqualTo(applicationId);
        assertThat(request.debitAccountRef()).isEqualTo("ACC-000001");
        assertThat(request.fee()).isEqualTo(FEE);
        assertThat(request.correlationId()).isEqualTo(ticket.correlationId());
    }

    @Test
    void execute_ShouldFailTicketAndApplicationTogether_WhenFeeIsDeclined() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Declined();

        executeUseCase.execute(ticket);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("FAILED");
        assertThat(row.get("failure_reason")).isEqualTo("FEE_COLLECTION_DEFINITIVE_FAILURE");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSEMENT_FAILED");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
        assertThat(feePort.requests).hasSize(1);
    }

    @Test
    void execute_ShouldKeepTicketAndApplication_WhenFeeAsksForRetry() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Retryable(FeeCollectionRetryReason.TIMEOUT);

        executeUseCase.execute(ticket);

        assertTicketStillHeld(applicationId);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
    }

    @Test
    void execute_ShouldCallFeeOutsideTransaction_WhenFeeIsCollected() {
        startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Collected("FEE-TXN-0001");

        executeUseCase.execute(ticket);

        assertThat(feePort.requests).hasSize(1);
        assertThat(feePort.transactionWasActive).isFalse();
    }

    @Test
    void execute_ShouldRollbackTicket_WhenApplicationChangedDuringFeeCall() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Declined();
        feePort.duringCall = () -> jdbcTemplate.update(
                "UPDATE loan_application SET version = version + 1 WHERE id = ?", applicationId);

        assertThatThrownBy(() -> executeUseCase.execute(ticket))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);

        assertTicketStillHeld(applicationId);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
    }

    @Test
    void execute_ShouldNotTouchApplication_WhenLeaseEndedDuringFeeCall() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Declined();
        feePort.duringCall = () -> CLOCK.advance(LEASE.plusSeconds(1));

        assertThatThrownBy(() -> executeUseCase.execute(ticket))
                .isInstanceOf(StaleDisbursementTransactionException.class);

        assertTicketStillHeld(applicationId);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
    }

    @Test
    void execute_ShouldNotSaveFeeReference_WhenLeaseEndedDuringFeeCall() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claim();
        feePort.result = new FeeCollectionResult.Collected("FEE-TXN-0001");
        feePort.duringCall = () -> CLOCK.advance(LEASE.plusSeconds(1));

        assertThatThrownBy(() -> executeUseCase.execute(ticket))
                .isInstanceOf(StaleDisbursementTransactionException.class);

        assertTicketStillHeld(applicationId);
        assertThat(ticketRow(applicationId).get("fee_transaction_ref")).isNull();
    }

    @Test
    void execute_ShouldCompleteTicketAndApplication_WhenCoreBooksTheTransfer() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result = new CoreDisbursementResult.Booked("CORE-0001");

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
        assertThat(corePort.requests).hasSize(1);
        CoreDisbursementRequest request = corePort.requests.get(0);
        assertThat(request.settlementAccountId()).isEqualTo("ACC-000001");
        assertThat(request.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(request.correlationId()).isEqualTo(ticket.correlationId());
    }

    /**
     * The fake core system reads the database outside any transaction, so it sees only committed
     * data. It must see the mark with the same transfer ID that it received.
     */
    @Test
    void execute_ShouldCommitMarkBeforeCoreCall_WhenCoreStepRuns() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result = new CoreDisbursementResult.Booked("CORE-0001");

        executeUseCase.execute(ticket);

        assertThat(corePort.transactionWasActive).isFalse();
        CoreDisbursementRequest request = corePort.requests.get(0);
        assertThat(corePort.rowsSeenDuringSend).hasSize(1);
        assertThat(corePort.rowsSeenDuringSend.get(0))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("core_trace_no", request.coreTraceNo());
        assertThat(coreRow(applicationId).get("core_trace_no")).isEqualTo(request.coreTraceNo());
    }

    @Test
    void execute_ShouldSaveUnknownAndKeepApplication_WhenCoreResultIsUnknown() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result =
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT);

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("core_trace_no")).isEqualTo(corePort.requests.get(0).coreTraceNo());
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("lease_owner")).isNull();
        Instant savedAt = ((Timestamp) row.get("updated_at")).toInstant();
        assertThat(((Timestamp) row.get("next_attempt_at")).toInstant())
                .isEqualTo(savedAt.plus(POLL_INTERVAL.value()));
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
    }

    @Test
    void execute_ShouldKeepFeeCollected_WhenCoreIsUnavailable() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.preparation = new CoreDisbursementPreparation.Unavailable();

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("FEE_COLLECTED");
        assertThat(row.get("core_trace_no")).isNull();
        assertThat(row.get("lease_owner")).isEqualTo(WORKER);
        assertThat(corePort.requests).isEmpty();
    }

    @Test
    void execute_ShouldRollbackTicket_WhenApplicationChangedDuringCoreCall() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result = new CoreDisbursementResult.Booked("CORE-0001");
        corePort.duringSend = () -> jdbcTemplate.update(
                "UPDATE loan_application SET version = version + 1 WHERE id = ?", applicationId);

        assertThatThrownBy(() -> executeUseCase.execute(ticket))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_DISBURSING");
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(row.get("lease_owner")).isEqualTo(WORKER);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
    }

    @Test
    void execute_ShouldNotTouchApplication_WhenLeaseEndedDuringCoreCall() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result = new CoreDisbursementResult.Booked("CORE-0001");
        corePort.duringSend = () -> CLOCK.advance(LEASE.plusSeconds(1));

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_DISBURSING");
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
    }

    @Test
    void execute_ShouldCompleteTicketAndApplication_WhenUnknownTransferIsBooked() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimUnknown();
        statusPort.result = new CoreDisbursementResult.Booked("CORE-0001");

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(row.get("next_attempt_at")).isNull();
        assertThat(row.get("lease_owner")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
        assertThat(statusPort.requests).containsExactly(new CoreStatusRequest(
                (UUID) row.get("core_trace_no"), ticket.correlationId()));
        assertThat(statusPort.transactionWasActive).isFalse();
        assertThat(corePort.requests).hasSize(1);
    }

    @Test
    void execute_ShouldCompleteTicketAndApplication_WhenDispatchedTransferIsBooked() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimDroppedBooking();
        statusPort.result = new CoreDisbursementResult.Booked("CORE-0001");

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(corePort.requests).hasSize(1);
    }

    @Test
    void execute_ShouldScheduleNewCheck_WhenUnknownTransferIsNotFound() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimUnknown();
        statusPort.result =
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.NOT_FOUND);

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("version")).isEqualTo(ticket.version() + 1);
        Instant savedAt = ((Timestamp) row.get("updated_at")).toInstant();
        assertThat(((Timestamp) row.get("next_attempt_at")).toInstant())
                .isEqualTo(savedAt.plus(POLL_INTERVAL.value()));
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
    }

    @Test
    void execute_ShouldMarkUnknown_WhenDispatchedTransferIsNotFound() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimDroppedBooking();
        statusPort.result =
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.NOT_FOUND);

        executeUseCase.execute(ticket);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("next_attempt_at")).isNotNull();
        assertThat(row.get("lease_owner")).isNull();
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
    }

    @Test
    void execute_ShouldRollbackTicket_WhenApplicationChangedDuringStatusCheck() {
        UUID applicationId = startDisbursement();
        DisbursementTransaction ticket = claimUnknown();
        Object oldNextAttemptAt = coreRow(applicationId).get("next_attempt_at");
        statusPort.result = new CoreDisbursementResult.Booked("CORE-0001");
        statusPort.duringCheck = () -> jdbcTemplate.update(
                "UPDATE loan_application SET version = version + 1 WHERE id = ?", applicationId);

        assertThatThrownBy(() -> executeUseCase.execute(ticket))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);

        Map<String, Object> row = coreRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(row.get("next_attempt_at")).isEqualTo(oldNextAttemptAt);
        assertThat(row.get("lease_owner")).isEqualTo(WORKER);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
    }

    /**
     * The application stays DISBURSING until the fee is refunded. A timeout can lead to the
     * same rejection through a status check, with only one transfer order in both cases.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void execute_ShouldFailOnlyAfterRefund_WhenCoreRejects(boolean afterTimeout) {
        UUID applicationId = startDisbursement();
        var rejection = new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED");
        if (afterTimeout) {
            DisbursementTransaction waitingForCheck = claimUnknown();
            statusPort.result = rejection;
            executeUseCase.execute(waitingForCheck);
            assertThat(statusPort.requests).containsExactly(new CoreStatusRequest(
                    waitingForCheck.coreTraceNo(), waitingForCheck.correlationId()));
        } else {
            DisbursementTransaction feeCollected = claimFeeCollected();
            corePort.result = rejection;
            executeUseCase.execute(feeCollected);
            assertThat(statusPort.requests).isEmpty();
        }

        assertThat(corePort.requests).hasSize(1);
        assertThat(feePort.requests).hasSize(1);
        assertThat(refundPort.requests).isEmpty();
        Map<String, Object> pending = coreRow(applicationId);
        assertThat(pending)
                .containsEntry("execution_status", "FEE_REFUNDING")
                .containsEntry("core_rejection_code", "ACCOUNT_CLOSED")
                .containsEntry("fee_transaction_ref", "FEE-TXN-0001")
                .containsEntry("core_trace_no", corePort.requests.get(0).coreTraceNo())
                .containsEntry("fee_refund_ref", null)
                .containsEntry("failure_reason", null)
                .containsEntry("lease_owner", null)
                .containsEntry("next_attempt_at", null);
        assertThat(pending.get("refund_operation_id")).isInstanceOf(UUID.class);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);

        refundPort.result = new FeeRefundResult.Refunded("REFUND-0001");
        DisbursementTransaction refunding = claim();
        executeUseCase.execute(refunding);

        assertThat(refundPort.transactionWasActive).isFalse();
        assertThat(refundPort.requests).containsExactly(new FeeRefundRequest(
                (UUID) pending.get("refund_operation_id"), feePort.requests.get(0).feeOperationId(),
                applicationId, FEE, refunding.correlationId()));
        assertThat(corePort.requests).hasSize(1);
        assertThat(feePort.requests).hasSize(1);
        assertThat(coreRow(applicationId))
                .containsEntry("execution_status", "FAILED")
                .containsEntry("failure_reason", "CORE_REJECTED_FEE_REFUNDED")
                .containsEntry("fee_refund_ref", "REFUND-0001")
                .containsEntry("refund_operation_id", pending.get("refund_operation_id"))
                .containsEntry("fee_transaction_ref", pending.get("fee_transaction_ref"))
                .containsEntry("core_trace_no", pending.get("core_trace_no"))
                .containsEntry("core_rejection_code", "ACCOUNT_CLOSED")
                .containsEntry("lease_owner", null);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSEMENT_FAILED");
        assertThat(applicationVersion(applicationId)).isEqualTo(2L);
    }

    /**
     * Makes an application in DISBURSING and a new ticket, using the real confirmation. The test
     * clock starts after the ticket exists, so the claim time is never before the creation time.
     */
    private UUID startDisbursement() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        confirmUseCase.confirm(ConfirmDisbursementFixture.command(applicationId));
        CLOCK.set(Instant.now().truncatedTo(ChronoUnit.MICROS));
        return applicationId;
    }

    private DisbursementTransaction claim() {
        return claimUseCase
                .claimNext(new ClaimDisbursementTransactionCommand(WORKER, CLOCK.instant(), LEASE))
                .orElseThrow();
    }

    /**
     * Collects the fee with the fake fee system, then claims the ticket again. The second claim
     * works because a ticket with the fee collected is free and waits for the core step.
     */
    private DisbursementTransaction claimFeeCollected() {
        feePort.result = new FeeCollectionResult.Collected("FEE-TXN-0001");
        executeUseCase.execute(claim());
        return claim();
    }

    /** Sends the transfer with no clear answer, then claims the ticket when the check is due. */
    private DisbursementTransaction claimUnknown() {
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result =
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT);
        executeUseCase.execute(ticket);
        CLOCK.advance(POLL_INTERVAL.value());
        return claim();
    }

    /**
     * The core system books the transfer, but the lease ends before the save. Claims the ticket
     * again while it is still CORE_DISBURSING.
     */
    private DisbursementTransaction claimDroppedBooking() {
        DisbursementTransaction ticket = claimFeeCollected();
        corePort.result = new CoreDisbursementResult.Booked("CORE-0001");
        corePort.duringSend = () -> CLOCK.advance(LEASE.plusSeconds(1));
        executeUseCase.execute(ticket);
        return claim();
    }

    private Map<String, Object> coreRow(UUID applicationId) {
        return jdbcTemplate.queryForMap(
                "SELECT execution_status, lease_owner, fee_transaction_ref, core_trace_no, "
                        + "core_reference_no, next_attempt_at, updated_at, version, "
                        + "failure_reason, core_rejection_code, refund_operation_id, fee_refund_ref"
                        + " FROM disbursement_transaction WHERE loan_application_id = ?",
                applicationId);
    }

    private void assertTicketStillHeld(UUID applicationId) {
        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("INIT");
        assertThat(row.get("lease_owner")).isEqualTo(WORKER);
        assertThat(row.get("failure_reason")).isNull();
    }

    private Map<String, Object> ticketRow(UUID applicationId) {
        return jdbcTemplate.queryForMap(
                "SELECT execution_status, lease_owner, fee_transaction_ref, failure_reason "
                        + "FROM disbursement_transaction WHERE loan_application_id = ?",
                applicationId);
    }

    private String applicationStatus(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                applicationId);
    }

    private long applicationVersion(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT version FROM loan_application WHERE id = ?", Long.class, applicationId);
    }

    /** A fee system that returns a set result and records every call. */
    static final class FakeCollectDisbursementFeePort implements CollectDisbursementFeePort {

        private final List<FeeCollectionRequest> requests = new ArrayList<>();
        private FeeCollectionResult result;
        private Runnable duringCall = () -> { };
        private boolean transactionWasActive;

        void reset() {
            requests.clear();
            result = null;
            duringCall = () -> { };
            transactionWasActive = false;
        }

        @Override
        public FeeCollectionResult collect(FeeCollectionRequest request) {
            transactionWasActive |= TransactionSynchronizationManager.isActualTransactionActive();
            requests.add(request);
            duringCall.run();
            return result;
        }
    }

    /**
     * A core system that returns a set result and records every call. During a send it reads the
     * database on its own, so it sees only data that is already committed.
     */
    static final class FakeDisburseThroughCorePort implements DisburseThroughCorePort {

        private static final PreparedCoreDisbursement PREPARED =
                new PreparedCoreDisbursement() { };

        private final JdbcTemplate jdbcTemplate;
        private final List<CoreDisbursementRequest> requests = new ArrayList<>();
        private final List<Map<String, Object>> rowsSeenDuringSend = new ArrayList<>();
        private CoreDisbursementPreparation preparation;
        private CoreDisbursementResult result;
        private Runnable duringSend = () -> { };
        private boolean transactionWasActive;

        FakeDisburseThroughCorePort(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
            reset();
        }

        void reset() {
            requests.clear();
            rowsSeenDuringSend.clear();
            preparation = new CoreDisbursementPreparation.Ready(PREPARED);
            result = null;
            duringSend = () -> { };
            transactionWasActive = false;
        }

        @Override
        public CoreDisbursementPreparation prepare() {
            return preparation;
        }

        @Override
        public CoreDisbursementResult send(
                PreparedCoreDisbursement prepared,
                CoreDisbursementRequest request) {
            transactionWasActive |= TransactionSynchronizationManager.isActualTransactionActive();
            requests.add(request);
            rowsSeenDuringSend.addAll(jdbcTemplate.queryForList(
                    "SELECT execution_status, core_trace_no FROM disbursement_transaction "
                            + "WHERE core_trace_no = ?",
                    request.coreTraceNo()));
            duringSend.run();
            return result;
        }
    }

    /** A core status check that returns a set result and records every question. */
    static final class FakeRefundDisbursementFeePort implements RefundDisbursementFeePort {

        private final List<FeeRefundRequest> requests = new ArrayList<>();
        private FeeRefundResult result;
        private boolean transactionWasActive;

        void reset() {
            requests.clear();
            result = null;
            transactionWasActive = false;
        }

        @Override
        public FeeRefundResult refund(FeeRefundRequest request) {
            transactionWasActive |= TransactionSynchronizationManager.isActualTransactionActive();
            requests.add(request);
            return result;
        }
    }

    static final class FakeCheckCoreStatusPort implements CheckCoreStatusPort {

        private final List<CoreStatusRequest> requests = new ArrayList<>();
        private CoreDisbursementResult result;
        private Runnable duringCheck = () -> { };
        private boolean transactionWasActive;

        void reset() {
            requests.clear();
            result = null;
            duringCheck = () -> { };
            transactionWasActive = false;
        }

        @Override
        public CoreDisbursementResult check(CoreStatusRequest request) {
            transactionWasActive |= TransactionSynchronizationManager.isActualTransactionActive();
            requests.add(request);
            duringCheck.run();
            return result;
        }
    }

    /** A clock that tests can set and move forward. */
    private static final class TestClock extends Clock {

        // Whole microseconds, like the app clock: PostgreSQL rounds extra digits on save.
        private Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        void set(Instant value) {
            now = value;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /**
     * The real adapter and the real service are beans too. {@code @Primary} makes the tests use
     * the fake fee system and a service built on it.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class FeeTestConfiguration {

        @Bean
        @Primary
        FakeCollectDisbursementFeePort fakeCollectDisbursementFeePort() {
            return new FakeCollectDisbursementFeePort();
        }

        @Bean
        @Primary
        FakeRefundDisbursementFeePort fakeRefundDisbursementFeePort() {
            return new FakeRefundDisbursementFeePort();
        }

        @Bean
        @Primary
        FakeDisburseThroughCorePort fakeDisburseThroughCorePort(JdbcTemplate jdbcTemplate) {
            return new FakeDisburseThroughCorePort(jdbcTemplate);
        }

        @Bean
        @Primary
        FakeCheckCoreStatusPort fakeCheckCoreStatusPort() {
            return new FakeCheckCoreStatusPort();
        }

        @Bean
        @Primary
        DisbursementOrchestrationService testDisbursementOrchestrationService(
                LoanApplicationStore loanApplicationStore,
                FakeCollectDisbursementFeePort feePort,
                FakeRefundDisbursementFeePort refundPort,
                FakeDisburseThroughCorePort corePort,
                FakeCheckCoreStatusPort statusPort,
                DisbursementExecutionTransaction transaction) {
            return new DisbursementOrchestrationService(
                    loanApplicationStore,
                    feePort,
                    refundPort,
                    FEE,
                    corePort,
                    statusPort,
                    POLL_INTERVAL,
                    new OperatorReviewDeadline(Duration.ofMinutes(30)),
                    transaction,
                    CLOCK);
        }
    }
}
