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
 * Owns the short database transactions used by underwriting execution.
 *
 * <p>This component does not call external providers. It commits a claim
 * before network work starts and stores each later transition in a separate
 * guarded transaction.</p>
 *
 * <p>A terminal business decision updates the loan application and the
 * underwriting execution atomically.</p>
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


    /**
     * Claims and commits at most one execution for the worker.
     *
     * @param command validated worker, lease, time, and attempt settings
     * @return the claimed execution, or an empty result when no work is available
     */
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

    /**
     * Stores a successful non-terminal step and releases its lease.
     *
     * @param execution claimed execution whose current step completed
     * @param outcomeCategory safe canonical outcome for the completed step
     * @param checkpointedAt transition time used by the active-lease guard
     */
    @Transactional
    public void checkpoint(
            UnderwritingExecution execution,
            String outcomeCategory,
            Instant checkpointedAt) {
        executionStore.checkpoint(
                new UnderwritingStepCheckpoint(guard(execution), outcomeCategory, checkpointedAt));
    }

    /**
     * Applies the final application decision and completes the execution atomically.
     *
     * <p>If the execution guard rejects the completion, Spring rolls back the
     * application update from the same transaction.</p>
     *
     * @param application current application snapshot used for optimistic locking
     * @param execution claimed execution that produced the final decision
     * @param finalStatus final application status
     * @param approvedAmount approved amount, or {@code null} for a non-approved result
     * @param outcomeCategory safe canonical outcome for the terminal step
     * @param completedAt transition time used by the active-lease guard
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

        // Keep execution completion in the same transaction. A stale or expired
        // claim must also roll back the application decision written above.
        executionStore.complete(
                new UnderwritingExecutionCompletion(
                        guard(execution), outcomeCategory, completedAt));
    }

    /**
     * Stores a safe technical failure without changing the loan application.
     *
     * @param execution claimed execution that could not complete its provider step
     * @param errorCode safe error code that contains no raw provider data
     * @param failedAt transition time used by the active-lease guard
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
