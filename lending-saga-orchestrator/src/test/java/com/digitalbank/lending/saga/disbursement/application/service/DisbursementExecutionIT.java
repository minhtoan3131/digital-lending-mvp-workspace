package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Checks fee collection on a real database with a fake fee system. The tests run outside a test
 * transaction, so they see the real saved result.
 *
 * <p>The test clock moves only inside the fee call, to show a lease that ends during the call.</p>
 */
@Import(DisbursementExecutionIT.FeeTestConfiguration.class)
class DisbursementExecutionIT extends AbstractSagaSpringBootIT {

    private static final String WORKER = "worker-a";
    private static final Duration LEASE = Duration.ofSeconds(15);
    private static final DisbursementFee FEE = new DisbursementFee(100_000L, "VND");
    private static final TestClock CLOCK = new TestClock();

    @Autowired
    private ConfirmDisbursementUseCase confirmUseCase;

    @Autowired
    private ClaimDisbursementTransactionUseCase claimUseCase;

    @Autowired
    private ExecuteDisbursementUseCase executeUseCase;

    @Autowired
    private FakeCollectDisbursementFeePort feePort;

    @BeforeEach
    void resetFeePort() {
        feePort.reset();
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

    /**
     * Makes an application in DISBURSING and a new ticket, using the real confirmation. The test
     * clock starts after the ticket exists, so the claim time is never before the creation time.
     */
    private UUID startDisbursement() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        confirmUseCase.confirm(ConfirmDisbursementFixture.command(applicationId));
        CLOCK.set(Instant.now());
        return applicationId;
    }

    private DisbursementTransaction claim() {
        return claimUseCase
                .claimNext(new ClaimDisbursementTransactionCommand(WORKER, CLOCK.instant(), LEASE))
                .orElseThrow();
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

    /** A clock that tests can set and move forward. */
    private static final class TestClock extends Clock {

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
        DisbursementOrchestrationService testDisbursementOrchestrationService(
                LoanApplicationStore loanApplicationStore,
                FakeCollectDisbursementFeePort feePort,
                DisbursementExecutionTransaction transaction) {
            return new DisbursementOrchestrationService(
                    loanApplicationStore, feePort, FEE, transaction, CLOCK);
        }
    }
}
