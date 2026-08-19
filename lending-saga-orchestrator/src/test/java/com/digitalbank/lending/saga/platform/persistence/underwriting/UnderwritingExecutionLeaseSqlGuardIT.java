package com.digitalbank.lending.saga.platform.persistence.underwriting;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.*;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingClaimRequest;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;


/**
 * Verifies the lease-expiry guard in the PostgreSQL JPQL query.
 *
 * <p>While domain unit tests verify in-memory lease guards, this integration test
 * executes the repository's update query directly against PostgreSQL to guarantee
 * that the database-level race condition protection (leaseUntil > updatedAt) is
 * strictly enforced.</p>
 */
class UnderwritingExecutionLeaseSqlGuardIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private UnderwritingExecutionStore executionStore;

    @Autowired
    private UnderwritingExecutionJpaRepository repository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void configureTransactionTemplate() {
        transactionTemplate = new TransactionTemplate(transactionManager);
    }


    /**
     * Verifies that the repository update query affects zero rows when the state transition
     * timestamp matches or exceeds the lease expiration time.
     */
    @Test
    void checkpoint_ShouldUpdateNoRow_WhenLeaseExpiresAtTransitionTime() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UnderwritingExecution ready = executionStore.findByLoanApplicationId(
                submitted.acceptance().loanApplicationId()).orElseThrow();
        Instant claimedAt = ready.updatedAt().plusSeconds(1);
        UnderwritingExecution claimed = executionStore.claimNext(new UnderwritingClaimRequest(
                "worker-a",
                claimedAt,
                Duration.ofSeconds(15),
                3)).orElseThrow();

        int updated = transactionTemplate.execute(status -> repository.checkpoint(
                claimed.underwritingExecutionId(),
                claimed.version(),
                UnderwritingStep.AML,
                "worker-a",
                UnderwritingExecutionStatus.PROCESSING,
                UnderwritingExecutionStatus.READY,
                UnderwritingStep.CIC,
                "AML_CLEAR",
                claimed.leaseUntil()));

        assertThat(updated).isZero();
        UnderwritingExecution stored = executionStore.findByLoanApplicationId(
                submitted.acceptance().loanApplicationId()).orElseThrow();
        assertThat(stored.executionStatus()).isEqualTo(UnderwritingExecutionStatus.PROCESSING);
        assertThat(stored.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(stored.leaseOwner()).isEqualTo("worker-a");
    }

    /**
     * Verifies that the terminal SQL update affects no row at the exact lease boundary.
     *
     * <p>This test calls the repository query directly so the database guard is proven
     * independently from the domain object. The stored execution must remain PROCESSING
     * at AML after the rejected update.</p>
     */
    @Test
    void finish_ShouldUpdateNoRow_WhenLeaseExpiresAtTransitionTime() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UnderwritingExecution ready = executionStore.findByLoanApplicationId(
                submitted.acceptance().loanApplicationId()).orElseThrow();
        Instant claimedAt = ready.updatedAt().plusSeconds(1);
        UnderwritingExecution claimed = executionStore.claimNext(new UnderwritingClaimRequest(
                "worker-a",
                claimedAt,
                Duration.ofSeconds(15),
                3)).orElseThrow();

        int updated = transactionTemplate.execute(status -> repository.finish(
                claimed.underwritingExecutionId(),
                claimed.version(),
                UnderwritingStep.AML,
                "worker-a",
                UnderwritingExecutionStatus.PROCESSING,
                UnderwritingExecutionStatus.COMPLETED,
                UnderwritingStep.COMPLETED,
                "AML_REJECT",
                null,
                claimed.leaseUntil()));

        assertThat(updated).isZero();
        UnderwritingExecution stored = executionStore.findByLoanApplicationId(
                submitted.acceptance().loanApplicationId()).orElseThrow();
        assertThat(stored.executionStatus()).isEqualTo(UnderwritingExecutionStatus.PROCESSING);
        assertThat(stored.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(stored.leaseOwner()).isEqualTo("worker-a");
        assertThat(stored.lastOutcomeCategory()).isNull();
    }



    /**
     * Creates a valid test command payload for submitting a loan application.
     *
     * @return populated SubmitApplicationCommand instance
     */
    private static SubmitApplicationCommand command() {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Personal expenses",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF)));
    }
}

