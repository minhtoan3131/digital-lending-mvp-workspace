package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementPreparation;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementUnknownReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisburseThroughCorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.disbursement.application.port.out.RefundDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;

/**
 * Checks the worker against a real database with fake fee and core systems.
 *
 * <p>A new worker object models a restart: the worker keeps no state, so a new worker must find
 * the ticket in the database.</p>
 *
 * <p>The test moves the clock to end a lease or to reach the next check. It never sleeps.</p>
 */
@Timeout(20)
@Import(DisbursementWorkerRecoveryIT.WorkerTestConfiguration.class)
class DisbursementWorkerRecoveryIT extends AbstractSagaSpringBootIT {

    private static final Duration LEASE = Duration.ofSeconds(15);

    /** The same value as core-status-poll-interval in application-test.yml. */
    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(5);

    /** The same value as operator-review-after in application-test.yml. */
    private static final Duration OPERATOR_REVIEW_AFTER = Duration.ofMinutes(30);

    @Autowired
    private ConfirmDisbursementUseCase confirmUseCase;

    @Autowired
    private ClaimDisbursementTransactionUseCase claimUseCase;

    @Autowired
    private ExecuteDisbursementUseCase executeUseCase;

    @Autowired
    private ScriptedFeePort feePort;

    @Autowired
    private ScriptedRefundPort refundPort;

    @Autowired
    private ScriptedCorePort corePort;

    @Autowired
    private ScriptedStatusPort statusPort;

    @Autowired
    private DisbursementTransactionStorePort ticketStore;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void resetTestDoubles() {
        feePort.reset();
        refundPort.reset();
        corePort.reset();
        statusPort.reset();
        clock.set(Instant.now().truncatedTo(ChronoUnit.MICROS));
    }

    /**
     * A ticket that exists before the worker starts is completed by the first poll. The poll
     * claims it twice: once for the fee and once for the transfer. Later polls do nothing.
     */
    @Test
    void poll_ShouldCompleteDisbursement_WhenTicketExistedBeforeWorkerStarted() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));
        DisbursementWorker worker = worker("worker-after-restart");

        worker.poll();
        pollAfterLeaseEnds(worker, 3);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(2);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(feePort.requests).hasSize(1);
        assertThat(corePort.requests).hasSize(1);
        assertThat(row.get("core_trace_no"))
                .isEqualTo(corePort.requests.get(0).coreTraceNo());
    }

    /**
     * A temporary failure saves nothing. The ticket can be claimed again only after its lease
     * ends. The second call uses the same fee operation ID. The same poll then sends the transfer.
     */
    @Test
    void poll_ShouldCollectFeeOnSecondClaim_WhenFirstCallAsksForRetry() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Retryable(FeeCollectionRetryReason.TIMEOUT));
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));
        DisbursementWorker worker = worker("worker-a");

        worker.poll();

        Map<String, Object> afterRetry = ticketRow(applicationId);
        assertThat(afterRetry.get("execution_status")).isEqualTo("INIT");
        assertThat(afterRetry.get("attempt_count")).isEqualTo(1);
        assertThat(feePort.requests).hasSize(1);

        worker.poll();

        assertThat(feePort.requests).hasSize(1);

        clock.advance(LEASE.plusSeconds(1));
        worker.poll();

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("attempt_count")).isEqualTo(3);
        assertThat(feePort.requests).hasSize(2);
        assertThat(feePort.requests.get(1).feeOperationId())
                .isEqualTo(feePort.requests.get(0).feeOperationId());
        assertThat(corePort.requests).hasSize(1);
    }

    /**
     * A token error comes before the mark, so nothing was sent. The ticket keeps its lease and
     * can be sent after the lease ends.
     */
    @Test
    void poll_ShouldSendOnLaterClaim_WhenTokenWasUnavailable() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.preparation = new CoreDisbursementPreparation.Unavailable();
        DisbursementWorker worker = worker("worker-a");

        worker.poll();

        Map<String, Object> afterTokenError = ticketRow(applicationId);
        assertThat(afterTokenError.get("execution_status")).isEqualTo("FEE_COLLECTED");
        assertThat(afterTokenError.get("core_trace_no")).isNull();
        assertThat(afterTokenError.get("lease_owner")).isEqualTo("worker-a");
        assertThat(afterTokenError.get("attempt_count")).isEqualTo(2);
        assertThat(corePort.requests).isEmpty();

        corePort.preparation = ScriptedCorePort.ready();
        corePort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));
        worker.poll();

        assertThat(corePort.requests).isEmpty();

        pollAfterLeaseEnds(worker, 1);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("attempt_count")).isEqualTo(3);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(feePort.requests).hasSize(1);
        assertThat(corePort.requests).hasSize(1);
    }

    /** An unknown result is saved. Later claims only ask for the status. */
    @Test
    void poll_ShouldNotSendAgain_WhenCoreResultIsUnknown() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT));
        statusPort.answerNotFound(3);

        worker("worker-a").poll();
        pollAfterLeaseEnds(worker("worker-b"), 3);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(5);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(3);
    }

    /**
     * The core system books the transfer, but the lease ends before the save. The result is
     * dropped. The same poll claims the ticket again and asks for the status.
     */
    @Test
    void poll_ShouldNotSendAgain_WhenBookedResultCannotBeSaved() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));
        corePort.duringSend = () -> clock.advance(LEASE.plusSeconds(1));
        statusPort.answerNotFound(4);

        worker("worker-a").poll();
        pollAfterLeaseEnds(worker("worker-b"), 3);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("core_reference_no")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(6);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(4);
    }

    /**
     * The exception stands for a process that stops during the send. No result is saved, as after
     * a real stop. Later claims only ask for the status.
     */
    @Test
    void poll_ShouldNotSendAgain_WhenWorkerFailsDuringSend() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.duringSend = () -> {
            throw new IllegalStateException("The test stops the send");
        };
        statusPort.answerNotFound(3);

        worker("worker-a").poll();
        pollAfterLeaseEnds(worker("worker-b"), 3);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(5);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(3);
    }

    /**
     * A worker saves the mark and then stops before the send. No later worker sends the order,
     * because it cannot know whether the order already left. It only asks for the status.
     */
    @Test
    void poll_ShouldNeverSend_WhenMarkedTicketWasAbandonedBeforeSend() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        executeUseCase.execute(claim("worker-a"));
        DisbursementTransaction ticket = claim("worker-a");
        ticketStore.recordCoreDispatching(
                        DisbursementExecutionGuard.from(ticket), UUID.randomUUID(), clock.instant())
                .orElseThrow();
        statusPort.answerNotFound(3);

        pollAfterLeaseEnds(worker("worker-b"), 3);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("attempt_count")).isEqualTo(5);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(corePort.requests).isEmpty();
        assertThat(statusPort.requests).hasSize(3);
    }

    /**
     * The transfer is booked, but the answer is lost. After a restart the new worker waits for the
     * check time, then asks until the core system confirms the transfer.
     */
    @Test
    void poll_ShouldCompleteByStatusCheck_WhenCoreBooksButAnswerIsLost() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT));
        statusPort.answerNotFound(1);
        statusPort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));

        worker("worker-before-restart").poll();
        DisbursementWorker restarted = worker("worker-after-restart");
        restarted.poll();

        assertThat(statusPort.requests).isEmpty();

        pollWhenCheckIsDue(restarted);

        assertThat(ticketRow(applicationId).get("execution_status"))
                .isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");

        pollWhenCheckIsDue(restarted);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(row.get("next_attempt_at")).isNull();
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(4);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(corePort.requests).hasSize(1);
        assertThat(row.get("core_trace_no"))
                .isEqualTo(corePort.requests.get(0).coreTraceNo());
        assertThat(statusPort.requests)
                .hasSize(2)
                .extracting(CoreStatusRequest::coreTraceNo)
                .containsOnly(corePort.requests.get(0).coreTraceNo());
    }

    /**
     * The booked result cannot be saved because the lease ended. The ticket stays in
     * CORE_DISBURSING, and the next claim completes it with a status check.
     */
    @Test
    void poll_ShouldCompleteInSamePoll_WhenBookedResultWasDropped() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));
        corePort.duringSend = () -> clock.advance(LEASE.plusSeconds(1));
        statusPort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));

        worker("worker-a").poll();

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("core_reference_no")).isEqualTo("CORE-0001");
        assertThat(row.get("attempt_count")).isEqualTo(3);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(1);
    }

    /**
     * The old worker stops while it holds the ticket. A new worker must wait for the lease to end,
     * then completes the ticket with a status check.
     */
    @Test
    void poll_ShouldCompleteDisbursement_WhenOldWorkerStoppedDuringSend() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.duringSend = () -> {
            throw new IllegalStateException("The test stops the send");
        };
        statusPort.results.add(new CoreDisbursementResult.Booked("CORE-0001"));

        worker("worker-before-restart").poll();
        DisbursementWorker restarted = worker("worker-after-restart");
        restarted.poll();

        assertThat(statusPort.requests).isEmpty();
        assertThat(ticketRow(applicationId).get("lease_owner"))
                .isEqualTo("worker-before-restart");

        pollAfterLeaseEnds(restarted, 1);

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("COMPLETED");
        assertThat(row.get("attempt_count")).isEqualTo(3);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSED");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(1);
    }

    /** No unknown reason ever fails the ticket or sends the transfer again. */
    @Test
    void poll_ShouldOnlyAskForStatus_WhenCoreStaysUnknownForManyRounds() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT));
        for (CoreDisbursementUnknownReason reason : CoreDisbursementUnknownReason.values()) {
            statusPort.results.add(new CoreDisbursementResult.Unknown(reason));
        }
        int rounds = CoreDisbursementUnknownReason.values().length;
        DisbursementWorker worker = worker("worker-a");

        worker.poll();
        for (int round = 0; round < rounds; round++) {
            pollWhenCheckIsDue(worker);
        }

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("CORE_TIMEOUT_UNKNOWN");
        assertThat(row.get("attempt_count")).isEqualTo(2 + rounds);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(rounds);
        assertThat(refundPort.requests).isEmpty();
    }

    /**
     * After the deadline, an unknown core result leaves the ticket for an operator. The ticket
     * keeps its status, the application stays DISBURSING, and no worker asks Core again, sends
     * the transfer again or refunds the fee.
     */
    @Test
    void poll_ShouldWaitForOperator_WhenCoreStaysUnknownPastDeadline() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(
                new CoreDisbursementResult.Unknown(CoreDisbursementUnknownReason.TIMEOUT));
        statusPort.answerNotFound(2);
        DisbursementWorker worker = worker("worker-a");

        worker.poll();
        pollWhenCheckIsDue(worker);
        assertThat(ticketRow(applicationId)).containsEntry("operator_review_reason", null);

        clock.advance(OPERATOR_REVIEW_AFTER);
        worker.poll();

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row)
                .containsEntry("execution_status", "CORE_TIMEOUT_UNKNOWN")
                .containsEntry("operator_review_reason", "CORE_OUTCOME_UNRESOLVED")
                .containsEntry("lease_owner", null);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");

        clock.advance(Duration.ofDays(1));
        worker("worker-b").poll();

        assertThat(ticketRow(applicationId)).isEqualTo(row);
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).hasSize(2);
        assertThat(refundPort.requests).isEmpty();
    }

    /**
     * A new worker must wait for the old lease and reuse the refund ID, even when the first
     * request may already have refunded the fee before the old worker stopped.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void poll_ShouldRetryRefundWithSavedId_WhenAnotherWorkerTakesOver(boolean responseLost) {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
        corePort.results.add(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));
        if (responseLost) {
            refundPort.duringRefund = () -> {
                throw new IllegalStateException("The worker stopped after the refund call");
            };
        } else {
            refundPort.result = new FeeRefundResult.Retryable(FeeRefundRetryReason.UNAVAILABLE);
        }

        worker("worker-before-restart").poll();

        Map<String, Object> pending = ticketRow(applicationId);
        assertThat(pending)
                .containsEntry("execution_status", "FEE_REFUNDING")
                .containsEntry("lease_owner", "worker-before-restart")
                .containsEntry("fee_refund_ref", null)
                .containsEntry("attempt_count", 3);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(refundPort.requests).hasSize(1);
        FeeRefundRequest first = refundPort.requests.get(0);
        assertThat(first.refundOperationId()).isEqualTo(pending.get("refund_operation_id"));

        refundPort.duringRefund = () -> { };
        refundPort.result = new FeeRefundResult.Refunded("REFUND-0001");
        DisbursementWorker restarted = worker("worker-after-restart");
        restarted.poll();

        assertThat(refundPort.requests).containsExactly(first);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");

        pollAfterLeaseEnds(restarted, 2);

        assertThat(refundPort.requests).containsExactly(first, first);
        assertThat(ticketRow(applicationId))
                .containsEntry("execution_status", "FAILED")
                .containsEntry("failure_reason", "CORE_REJECTED_FEE_REFUNDED")
                .containsEntry("refund_operation_id", first.refundOperationId())
                .containsEntry("fee_refund_ref", "REFUND-0001")
                .containsEntry("lease_owner", null)
                .containsEntry("attempt_count", 4);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSEMENT_FAILED");
        assertThat(feePort.requests).hasSize(1);
        assertThat(corePort.requests).hasSize(1);
        assertThat(statusPort.requests).isEmpty();
    }

    /**
     * Builds a worker that handles up to ten tickets per poll, as the real configuration does.
     */
    private DisbursementWorker worker(String workerId) {
        return new DisbursementWorker(
                claimUseCase,
                executeUseCase,
                new DisbursementWorkerProperties(
                        true,
                        workerId,
                        Duration.ofMillis(100),
                        10,
                        LEASE,
                        Duration.ofSeconds(1),
                        CHECK_INTERVAL,
                        OPERATOR_REVIEW_AFTER),
                clock);
    }

    private DisbursementTransaction claim(String workerId) {
        return claimUseCase
                .claimNext(new ClaimDisbursementTransactionCommand(
                        workerId, clock.instant(), LEASE))
                .orElseThrow();
    }

    /**
     * Ends any lease and polls again, many times. A ticket that can still be claimed would be
     * claimed here.
     */
    private void pollAfterLeaseEnds(DisbursementWorker worker, int times) {
        for (int round = 0; round < times; round++) {
            clock.advance(LEASE.plusSeconds(1));
            worker.poll();
        }
    }

    private void pollWhenCheckIsDue(DisbursementWorker worker) {
        clock.advance(CHECK_INTERVAL);
        worker.poll();
    }


    /**
     * Makes an approved application and confirms the disbursement. The real confirmation creates
     * the new ticket.
     */
    private UUID startDisbursement() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        confirmUseCase.confirm(new ConfirmDisbursementCommand(
                applicationId,
                "customer-user-001",
                "CIF000001",
                UUID.randomUUID(),
                UUID.randomUUID(),
                50_000_000L));
        return applicationId;
    }

    private Map<String, Object> ticketRow(UUID applicationId) {
        return jdbcTemplate.queryForMap(
                "SELECT execution_status, lease_owner, fee_transaction_ref, core_trace_no, "
                        + "core_reference_no, attempt_count, next_attempt_at, refund_operation_id, "
                        + "fee_refund_ref, failure_reason, operator_review_reason "
                        + "FROM disbursement_transaction WHERE loan_application_id = ?",
                applicationId);
    }

    private String applicationStatus(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                applicationId);
    }

    /** A fee system that returns the queued results in order and records every call. */
    static final class ScriptedFeePort implements CollectDisbursementFeePort {

        private final Queue<FeeCollectionResult> results = new ArrayDeque<>();
        private final List<FeeCollectionRequest> requests = new ArrayList<>();

        void reset() {
            results.clear();
            requests.clear();
        }

        @Override
        public FeeCollectionResult collect(FeeCollectionRequest request) {
            requests.add(request);
            return results.remove();
        }
    }

    static final class ScriptedRefundPort implements RefundDisbursementFeePort {

        private final List<FeeRefundRequest> requests = new ArrayList<>();
        private FeeRefundResult result;
        private Runnable duringRefund = () -> { };

        void reset() {
            requests.clear();
            result = null;
            duringRefund = () -> { };
        }

        @Override
        public FeeRefundResult refund(FeeRefundRequest request) {
            requests.add(request);
            duringRefund.run();
            return result;
        }
    }

    /**
     * A core system that returns the queued results in order and records every order it receives.
     * {@code duringSend} runs after the order arrives and before the answer returns.
     */
    static final class ScriptedCorePort implements DisburseThroughCorePort {

        private static final PreparedCoreDisbursement PREPARED =
                new PreparedCoreDisbursement() { };

        private final Queue<CoreDisbursementResult> results = new ArrayDeque<>();
        private final List<CoreDisbursementRequest> requests = new ArrayList<>();
        private CoreDisbursementPreparation preparation = ready();
        private Runnable duringSend = () -> { };

        static CoreDisbursementPreparation ready() {
            return new CoreDisbursementPreparation.Ready(PREPARED);
        }

        void reset() {
            results.clear();
            requests.clear();
            preparation = ready();
            duringSend = () -> { };
        }

        @Override
        public CoreDisbursementPreparation prepare() {
            return preparation;
        }

        @Override
        public CoreDisbursementResult send(
                PreparedCoreDisbursement prepared,
                CoreDisbursementRequest request) {
            requests.add(request);
            duringSend.run();
            return results.remove();
        }
    }

    /** A clock that tests can set and move forward. */
    static final class MutableClock extends Clock {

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
     * The real adapters and the real clock are beans too. {@code @Primary} makes the whole context
     * use the fake outside systems and the test clock.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class WorkerTestConfiguration {

        @Bean
        @Primary
        ScriptedFeePort scriptedFeePort() {
            return new ScriptedFeePort();
        }

        @Bean
        @Primary
        ScriptedRefundPort scriptedRefundPort() {
            return new ScriptedRefundPort();
        }

        @Bean
        @Primary
        ScriptedCorePort scriptedCorePort() {
            return new ScriptedCorePort();
        }

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        ScriptedStatusPort scriptedStatusPort() {
            return new ScriptedStatusPort();
        }
    }

    /** A core status check that returns the queued results in order and records every question. */
    static final class ScriptedStatusPort implements CheckCoreStatusPort {

        private final Queue<CoreDisbursementResult> results = new ArrayDeque<>();
        private final List<CoreStatusRequest> requests = new ArrayList<>();

        void reset() {
            results.clear();
            requests.clear();
        }

        void answerNotFound(int times) {
            for (int index = 0; index < times; index++) {
                results.add(new CoreDisbursementResult.Unknown(
                        CoreDisbursementUnknownReason.NOT_FOUND));
            }
        }

        @Override
        public CoreDisbursementResult check(CoreStatusRequest request) {
            requests.add(request);
            return results.remove();
        }
    }

}
