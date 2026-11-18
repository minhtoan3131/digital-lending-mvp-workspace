package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.loanapplication.api.ApplyUnderwritingDecisionCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Owns the short database transactions of underwriting execution.
 *
 * <p>It calls no external provider. A claim commits before network work starts. Each later
 * transition uses its own guarded transaction. A final decision updates the loan application and
 * the execution atomically.</p>
 */
@Component
public class UnderwritingExecutionTransaction
        implements ClaimUnderwritingExecutionUseCase {

    private final UnderwritingExecutionStore executionStore;
    private final LoanApplicationStore loanApplicationStore;

    private static final String OPERATIONAL_FAILURE = "OPERATIONAL_FAILURE";

    public UnderwritingExecutionTransaction(
            LoanApplicationStore loanApplicationStore,
            UnderwritingExecutionStore executionStore) {
        this.loanApplicationStore = loanApplicationStore;
        this.executionStore = executionStore;
    }


    @Override
    @Transactional
    public Optional<UnderwritingExecution> claimNext(
            ClaimUnderwritingExecutionCommand command) {

        return executionStore.claimNext(
                new UnderwritingClaimRequest(
                        command.leaseOwner(),
                        command.claimedAt(),
                        command.leaseDuration(),
                        command.maxAttempts()));
    }

    @Transactional
    public void checkpoint(
            UnderwritingExecution execution,
            String outcomeCategory,
            Instant checkpointedAt) {
        executionStore.checkpoint(
                new UnderwritingStepCheckpoint(guard(execution), outcomeCategory, checkpointedAt));
    }

    /**
     * If the execution guard rejects the completion, Spring rolls back the application update too.
     */
    @Transactional
    public void complete(
            LoanApplicationData application,
            UnderwritingExecution execution,
            LoanApplicationStatus finalStatus,
            Long approvedAmount,
            String outcomeCategory,
            Instant completedAt) {
        loanApplicationStore.applyUnderwritingDecision(
                new ApplyUnderwritingDecisionCommand(
                        application.loanApplicationId(),
                        application.version(),
                        finalStatus,
                        approvedAmount,
                        completedAt));

        executionStore.complete(
                new UnderwritingExecutionCompletion(
                        guard(execution), outcomeCategory, completedAt));
    }

    /**
     * Stores a safe technical failure without changing the loan application.
     */
    @Transactional
    public void failOperationally(
            UnderwritingExecution execution,
            String errorCode,
            Instant failedAt) {
        executionStore.failOperationally(
                new UnderwritingOperationalFailure(
                        guard(execution), OPERATIONAL_FAILURE, errorCode, failedAt));
    }


    private static UnderwritingExecutionGuard guard(UnderwritingExecution execution) {
        return new UnderwritingExecutionGuard(
                execution.underwritingExecutionId(),
                execution.version(),
                execution.currentStep(),
                execution.leaseOwner());
    }



}
