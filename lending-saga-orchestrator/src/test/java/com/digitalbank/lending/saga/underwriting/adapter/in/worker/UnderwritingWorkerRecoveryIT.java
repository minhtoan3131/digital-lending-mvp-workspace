package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.SubmitDocumentCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.EvaluateUnderwritingRulePort;
import com.digitalbank.lending.saga.underwriting.application.port.out.LoadCreditAssessmentPort;
import com.digitalbank.lending.saga.underwriting.application.port.out.ScreenAmlPort;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingProviderContext;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingRuleFacts;
import com.digitalbank.lending.saga.underwriting.application.port.out.VerifyIdentityPort;
import com.digitalbank.lending.saga.underwriting.application.service.UnderwritingExecutionTransaction;
import com.digitalbank.lending.saga.underwriting.application.service.UnderwritingOrchestrationService;
import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingDecision;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies worker recovery against durable PostgreSQL execution state.
 *
 * <p>The tests create the loan application before constructing the worker. This
 * models a process restart: work ownership is not kept in worker memory and a new
 * worker must discover the committed intent through the claim use case.</p>
 *
 * <p>Provider ports are deterministic fakes because these tests isolate worker,
 * lease, transaction, and persistence behavior. Real network provider integration
 * is covered by the service acceptance script.</p>
 */
@Timeout(20)
class UnderwritingWorkerRecoveryIT extends AbstractSagaSpringBootIT {

    private static final Duration LEASE_DURATION = Duration.ofSeconds(15);

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private UnderwritingExecutionStore executionStore;

    @Autowired
    private ClaimUnderwritingExecutionUseCase claimUseCase;

    @Autowired
    private UnderwritingExecutionTransaction executionTransaction;

    /**
     * Proves that an intent committed before worker startup is not lost.
     *
     * <p>One polling run has a batch size of four, so the worker claims AML, CIC,
     * eKYC, and RULE in sequence. The configured maxAttempts remains three because
     * the counter is per-step and resets after every successful checkpoint.</p>
     */
    @Test
    void poll_ShouldCompleteDurableIntent_WhenWorkerStartsAfterSubmission() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UnderwritingExecution intent = execution(submitted);
        MutableClock clock = new MutableClock(
                intent.updatedAt().plusSeconds(1),
                ZoneOffset.UTC);
        HappyPathProviders providers = new HappyPathProviders();

        assertThat(intent.executionStatus()).isEqualTo(UnderwritingExecutionStatus.READY);
        assertThat(intent.currentStep()).isEqualTo(UnderwritingStep.AML);

        worker("worker-after-restart", clock, providers).poll();

        assertApproved(submitted, providers);
    }

    /**
     * Proves that a new worker can reclaim an expired step and finish the pipeline.
     *
     * <p>The first worker claims AML and then stops before calling a provider. After
     * the lease expires, a new worker reclaims the same step. No second execution is
     * created and the old in-memory claim is not needed for recovery.</p>
     */
    @Test
    void poll_ShouldReclaimAndComplete_WhenPreviousWorkerLeaseExpires() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UnderwritingExecution intent = execution(submitted);
        MutableClock clock = new MutableClock(
                intent.updatedAt().plusSeconds(1),
                ZoneOffset.UTC);

        UnderwritingExecution abandoned = claimUseCase.claimNext(
                new ClaimUnderwritingExecutionCommand(
                        "worker-before-restart",
                        clock.instant(),
                        LEASE_DURATION,
                        3)).orElseThrow();

        assertThat(abandoned.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.PROCESSING);
        assertThat(abandoned.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(abandoned.attemptCount()).isEqualTo(1);

        clock.advance(LEASE_DURATION.plusSeconds(1));
        HappyPathProviders providers = new HappyPathProviders();

        worker("worker-after-restart", clock, providers).poll();

        assertApproved(submitted, providers);
    }

    private UnderwritingWorker worker(
            String workerId,
            Clock clock,
            HappyPathProviders providers) {
        UnderwritingOrchestrationService orchestration =
                new UnderwritingOrchestrationService(
                        loanApplicationStore,
                        providers,
                        providers,
                        providers,
                        providers,
                        executionTransaction,
                        clock);

        return new UnderwritingWorker(
                claimUseCase,
                orchestration,
                workerProperties(workerId),
                clock);
    }

    private void assertApproved(
            SubmitApplicationResult submitted,
            HappyPathProviders providers) {
        UUID applicationId = submitted.acceptance().loanApplicationId();
        LoanApplicationData application = loanApplicationStore.findById(
                applicationId).orElseThrow();
        UnderwritingExecution execution = executionStore.findByLoanApplicationId(
                applicationId).orElseThrow();

        assertThat(application.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(application.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(execution.executionStatus()).isEqualTo(UnderwritingExecutionStatus.COMPLETED);
        assertThat(execution.currentStep()).isEqualTo(UnderwritingStep.COMPLETED);
        assertThat(execution.lastOutcomeCategory()).isEqualTo("RULE_APPROVE");
        assertThat(execution.leaseOwner()).isNull();
        assertThat(execution.leaseUntil()).isNull();
        assertThat(execution.attemptCount()).isEqualTo(1);
        assertThat(executionStore.count()).isEqualTo(1);
        assertThat(providers.calls()).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC,
                UnderwritingStep.RULE);
    }

    private UnderwritingExecution execution(SubmitApplicationResult submitted) {
        return executionStore.findByLoanApplicationId(
                submitted.acceptance().loanApplicationId()).orElseThrow();
    }

    private static UnderwritingWorkerProperties workerProperties(String workerId) {
        return new UnderwritingWorkerProperties(
                true,
                workerId,
                Duration.ofMillis(100),
                4,
                LEASE_DURATION,
                Duration.ofSeconds(1),
                3);
    }

    private static SubmitApplicationCommand command() {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                UUID.randomUUID(),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Personal expenses",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF)));
    }

    /**
     * Records the exact provider step order and returns the approved baseline.
     */
    private static final class HappyPathProviders
            implements ScreenAmlPort,
            LoadCreditAssessmentPort,
            VerifyIdentityPort,
            EvaluateUnderwritingRulePort {

        private final List<UnderwritingStep> calls = new ArrayList<>();

        List<UnderwritingStep> calls() {
            return List.copyOf(calls);
        }

        @Override
        public AmlAssessment screen(UnderwritingProviderContext context) {
            calls.add(UnderwritingStep.AML);
            return AmlAssessment.CLEAR;
        }

        @Override
        public CreditAssessment load(UnderwritingProviderContext context) {
            calls.add(UnderwritingStep.CIC);
            return CreditAssessment.ACCEPTABLE;
        }

        @Override
        public IdentityAssessment verify(UnderwritingProviderContext context) {
            calls.add(UnderwritingStep.EKYC);
            return IdentityAssessment.VERIFIED;
        }

        @Override
        public UnderwritingDecision evaluate(UnderwritingRuleFacts facts) {
            calls.add(UnderwritingStep.RULE);
            return UnderwritingDecision.approve(50_000_000L);
        }
    }

    /**
     * Provides a deterministic, controllable time source without requiring
     * thread sleeping in recovery tests.
     */
    private static final class MutableClock extends Clock {

        private Instant current;
        private final ZoneId zone;

        /**
         * Constructs a MutableClock with an initial instant and time zone.
         *
         * @param current the initial point in time
         * @param zone    the time zone identifier
         */
        private MutableClock(Instant current, ZoneId zone) {
            this.current = Objects.requireNonNull(current);
            this.zone = Objects.requireNonNull(zone);
        }

        /**
         * Advances the clock forward by the specified duration.
         *
         * @param duration the duration to advance
         */
        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return new MutableClock(current, newZone);
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

}
