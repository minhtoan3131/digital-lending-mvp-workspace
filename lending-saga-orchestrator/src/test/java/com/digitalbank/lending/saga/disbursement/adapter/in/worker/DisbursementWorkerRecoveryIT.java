package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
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

/**
 * Checks the worker against a real database and a fake fee system.
 *
 * <p>The ticket is created before the worker is built. This models a restart: the worker keeps
 * no state, so a new worker must find the ticket by claiming it.</p>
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
    private MutableClock clock;

    @BeforeEach
    void resetTestDoubles() {
        feePort.reset();
        clock.set(Instant.now());
    }

    /**
     * A ticket that exists before the worker starts is collected by the first poll.
     */
    @Test
    void poll_ShouldCollectFee_WhenTicketExistedBeforeWorkerStarted() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));

        worker("worker-after-restart").poll();

        Map<String, Object> row = ticketRow(applicationId);
        assertThat(row.get("execution_status")).isEqualTo("FEE_COLLECTED");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("attempt_count")).isEqualTo(1);
        assertThat(feePort.requests).hasSize(1);
    }

    /**
     * A temporary failure saves nothing. The ticket can be claimed again only after its lease
     * ends. The second call uses the same fee operation ID.
     */
    @Test
    void poll_ShouldCollectFeeOnSecondClaim_WhenFirstCallAsksForRetry() {
        UUID applicationId = startDisbursement();
        feePort.results.add(new FeeCollectionResult.Retryable(FeeCollectionRetryReason.TIMEOUT));
        feePort.results.add(new FeeCollectionResult.Collected("FEE-TXN-0001"));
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
        assertThat(row.get("execution_status")).isEqualTo("FEE_COLLECTED");
        assertThat(row.get("fee_transaction_ref")).isEqualTo("FEE-TXN-0001");
        assertThat(row.get("attempt_count")).isEqualTo(2);
        assertThat(feePort.requests).hasSize(2);
        assertThat(feePort.requests.get(1).feeOperationId())
                .isEqualTo(feePort.requests.get(0).feeOperationId());
    }

    /**
     * Builds a worker that handles one step per poll. This test has no fake core system yet.
     */
    private DisbursementWorker worker(String workerId) {
        return new DisbursementWorker(
                claimUseCase,
                executeUseCase,
                new DisbursementWorkerProperties(
                        true, workerId, Duration.ofMillis(100), 1, LEASE, Duration.ofSeconds(1)),
                clock);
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
                "SELECT execution_status, lease_owner, fee_transaction_ref, attempt_count "
                        + "FROM disbursement_transaction WHERE loan_application_id = ?",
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
     * The real fee adapter and the real clock are beans too. {@code @Primary} makes the whole
     * context use the fake fee system and the test clock.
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
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
