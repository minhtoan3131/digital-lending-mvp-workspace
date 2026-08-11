package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.*;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingClaimRequest;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionGuard;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingStepCheckpoint;
import com.digitalbank.lending.saga.underwriting.domain.StaleUnderwritingExecutionException;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Verifies durable intent, database claim, reclaim, and stale-worker guards.
 */
@Timeout(20)
class UnderwritingExecutionPersistenceIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private UnderwritingExecutionStore executionStore;

    @Test
    void submit_ShouldPersistReadyAmlIntent_WhenRequestIsNew() {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());

        UnderwritingExecution execution = executionStore.findByLoanApplicationId(
                result.acceptance().loanApplicationId()).orElseThrow();

        assertThat(execution.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.READY);
        assertThat(execution.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(execution.attemptCount()).isZero();
        assertThat(execution.leaseOwner()).isNull();
        assertThat(execution.correlationId().version()).isEqualTo(4);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(executionStore.count()).isEqualTo(1);
    }

    @Test
    void claimNext_ShouldAllowOnlyOneWinner_WhenTwoWorkersRace() throws Exception {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());
        Instant claimedAt = claimTime(result);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Optional<UnderwritingExecution>> first = executor.submit(
                    () -> executionStore.claimNext(claim("worker-a", claimedAt)));
            Future<Optional<UnderwritingExecution>> second = executor.submit(
                    () -> executionStore.claimNext(claim("worker-b", claimedAt)));

            List<Optional<UnderwritingExecution>> results = List.of(
                    first.get(),
                    second.get());

            assertThat(results).filteredOn(Optional::isPresent).hasSize(1);
        }

        assertThat(executionStore.count()).isEqualTo(1);
    }

    @Test
    void claimNext_ShouldReclaimExpiredLeaseAndRejectOldCheckpoint() {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());
        Instant claimedAt = claimTime(result);
        UnderwritingExecution first = executionStore.claimNext(
                claim("worker-a", claimedAt)).orElseThrow();
        UnderwritingExecution reclaimed = executionStore.claimNext(
                claim("worker-b", claimedAt.plusSeconds(16))).orElseThrow();

        UnderwritingExecutionGuard staleGuard = new UnderwritingExecutionGuard(
                first.underwritingExecutionId(),
                first.version(),
                first.currentStep(),
                first.leaseOwner());

        assertThatThrownBy(() -> executionStore.checkpoint(
                new UnderwritingStepCheckpoint(
                        staleGuard,
                        "AML_CLEAR",
                        claimedAt.plusSeconds(17))))
                .isInstanceOf(StaleUnderwritingExecutionException.class);

        assertThat(reclaimed.attemptCount()).isEqualTo(2);
        assertThat(reclaimed.leaseOwner()).isEqualTo("worker-b");
        assertThat(executionStore.findByLoanApplicationId(
                result.acceptance().loanApplicationId()).orElseThrow())
                .isEqualTo(reclaimed);
    }

    @Test
    void checkpoint_ShouldMoveToCicAndIncrementVersion_WhenGuardMatches() {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());
        Instant claimedAt = claimTime(result);
        UnderwritingExecution claimed = executionStore.claimNext(
                claim("worker-a", claimedAt)).orElseThrow();

        UnderwritingExecution checkpointed = executionStore.checkpoint(
                new UnderwritingStepCheckpoint(
                        guard(claimed),
                        "AML_CLEAR",
                        claimedAt.plusSeconds(1)));

        assertThat(checkpointed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.READY);
        assertThat(checkpointed.currentStep()).isEqualTo(UnderwritingStep.CIC);
        assertThat(checkpointed.version()).isEqualTo(claimed.version() + 1);
        assertThat(checkpointed.leaseOwner()).isNull();
        assertThat(checkpointed.attemptCount()).isZero();
    }

    @Test
    void claimNext_ShouldPersistOperationalFailure_WhenAttemptLimitIsExceeded() {
        SubmitApplicationResult result = submitApplicationUseCase.submit(command());
        Instant firstClaimAt = claimTime(result);

        executionStore.claimNext(claim("worker-a", firstClaimAt)).orElseThrow();
        executionStore.claimNext(
                claim("worker-b", firstClaimAt.plusSeconds(16))).orElseThrow();
        executionStore.claimNext(
                claim("worker-c", firstClaimAt.plusSeconds(32))).orElseThrow();

        Optional<UnderwritingExecution> fourth = executionStore.claimNext(
                claim("worker-d", firstClaimAt.plusSeconds(48)));
        UnderwritingExecution stored = executionStore.findByLoanApplicationId(
                result.acceptance().loanApplicationId()).orElseThrow();

        assertThat(fourth).isEmpty();
        assertThat(stored.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.OPERATIONAL_FAILED);
        assertThat(stored.attemptCount()).isEqualTo(3);
        assertThat(stored.lastErrorCode())
                .isEqualTo("UNDERWRITING_ATTEMPT_LIMIT_EXCEEDED");
    }

    @Test
    void applyDecision_ShouldApprovePendingApplication_WhenVersionMatches() {
        // Step 1: Submit a new loan application to establish initial PENDING_EVALUATION state
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        LoanApplicationData pending = loanApplicationStore.findById(
                submitted.acceptance().loanApplicationId()).orElseThrow();

        // Step 2: Apply an APPROVED underwriting decision to the pending application
        LoanApplicationData approved = loanApplicationStore.applyUnderwritingDecision(
                new ApplyUnderwritingDecisionCommand(
                        pending.loanApplicationId(),
                        pending.version(),
                        LoanApplicationStatus.APPROVED,
                        50_000_000L,
                        pending.updatedAt().plusSeconds(1)));

        // Step 3: Replay the original submit command to verify idempotency snapshot isolation
        SubmitApplicationResult replay = submitApplicationUseCase.submit(command());

        // Assertions: Verify application updated state and optimistic version
        assertThat(approved.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(approved.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(approved.version()).isEqualTo(pending.version() + 1);

        // Assertions: Verify replay response returns the original submit snapshot immutable status
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.acceptance().applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);
    }

    @Test
    void applyDecision_ShouldRejectStaleDecision_WhenApplicationIsAlreadyTerminal() {
        // Step 1: Submit a new application and fetch pending data
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        LoanApplicationData pending = loanApplicationStore.findById(
                submitted.acceptance().loanApplicationId()).orElseThrow();

        ApplyUnderwritingDecisionCommand decisionCommand =
                new ApplyUnderwritingDecisionCommand(
                        pending.loanApplicationId(),
                        pending.version(),
                        LoanApplicationStatus.REJECTED,
                        null,
                        pending.updatedAt().plusSeconds(1));

        // Step 2: Apply the REJECT decision for the first time (transitions application to terminal state REJECTED)
        loanApplicationStore.applyUnderwritingDecision(decisionCommand);

        // Step 3: Attempting to apply a decision again with the stale version/state must throw an exception
        assertThatThrownBy(() -> loanApplicationStore.applyUnderwritingDecision(decisionCommand))
                .isInstanceOf(StaleLoanApplicationDecisionException.class);
    }


    @Test
    void database_ShouldRejectNegativeVersion() {
        UUID executionId = createExecutionId();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE underwriting_execution SET version = -1 WHERE id = ?",
                executionId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectUpdateTimeBeforeCreateTime() {
        UUID executionId = createExecutionId();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE underwriting_execution
                SET updated_at = created_at - INTERVAL '1 second'
                WHERE id = ?
                """,
                executionId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectCompletedExecutionWithoutOutcome() {
        UUID executionId = createExecutionId();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE underwriting_execution
                SET execution_status = 'COMPLETED',
                    current_step = 'COMPLETED',
                    last_outcome_category = NULL
                WHERE id = ?
                """,
                executionId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectErrorCodeOutsideOperationalFailure() {
        UUID executionId = createExecutionId();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE underwriting_execution
                SET last_error_code = 'UNEXPECTED_ERROR'
                WHERE id = ?
                """,
                executionId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectUnsafeOutcomeCategory() {
        UUID executionId = createExecutionId();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE underwriting_execution
                SET last_outcome_category = 'raw provider detail'
                WHERE id = ?
                """,
                executionId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }




    private static UnderwritingClaimRequest claim(String owner, Instant claimedAt) {
        return new UnderwritingClaimRequest(
                owner,
                claimedAt,
                Duration.ofSeconds(15),
                3);
    }

    private static UnderwritingExecutionGuard guard(UnderwritingExecution execution) {
        return new UnderwritingExecutionGuard(
                execution.underwritingExecutionId(),
                execution.version(),
                execution.currentStep(),
                execution.leaseOwner());
    }

    private Instant claimTime(SubmitApplicationResult result) {
        return executionStore.findByLoanApplicationId(
                        result.acceptance().loanApplicationId())
                .orElseThrow()
                .updatedAt()
                .plusSeconds(1);
    }

    private static SubmitApplicationCommand command() {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF)));
    }

    /**
     * Creates one valid execution and returns its ID for direct constraint tests.
     */
    private UUID createExecutionId() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        return executionStore.findByLoanApplicationId(
                        submitted.acceptance().loanApplicationId())
                .orElseThrow()
                .underwritingExecutionId();
    }

}

