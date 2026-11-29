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
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;

/**
 * Checks the worker against a real database with a fake fee system and a fake core system.
 *
 * <p>Most tests create the ticket before they build the worker. This models a restart: the worker
 * keeps no state, so a new worker must find the ticket by claiming it.</p>
 *
 * <p>The test moves the clock to end a lease. It never sleeps.</p>
 */
@Timeout(20)
@Import(DisbursementWorkerRecoveryIT.WorkerTestConfiguration.class)
class DisbursementWorkerRecoveryIT extends AbstractSagaSpringBootIT {

    private static final Duration LEASE = Duration.ofSeconds(15);

    @Autowired
    private ConfirmDisbursementUseCase confirmUseCase;

    @Autowired
    private ClaimDisbursementTransactionUseCase claimUseCase;

    @Autowired
    private ExecuteDisbursementUseCase executeUseCase;

    @Autowired
    private ScriptedFeePort feePort;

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
        corePort.reset();
        statusPort.reset();
        clock.set(Instant.now());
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
                        Duration.ofSeconds(5)),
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
                        + "core_reference_no, attempt_count "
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

        private Instant now = Instant.now();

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
