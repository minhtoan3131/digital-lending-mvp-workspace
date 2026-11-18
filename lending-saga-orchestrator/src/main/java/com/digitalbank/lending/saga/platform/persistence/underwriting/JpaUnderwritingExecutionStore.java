package com.digitalbank.lending.saga.platform.persistence.underwriting;

import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingClaimRequest;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionCompletion;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionGuard;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingOperationalFailure;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingStepCheckpoint;
import com.digitalbank.lending.saga.underwriting.domain.StaleUnderwritingExecutionException;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * JPA implementation of {@link UnderwritingExecutionStore}.
 *
 * <p>It handles the first insert, worker claims, step checkpoints and final results with guarded
 * database updates.</p>
 */
@Component
class JpaUnderwritingExecutionStore implements UnderwritingExecutionStore {

    private final UnderwritingExecutionJpaRepository repository;

    JpaUnderwritingExecutionStore(UnderwritingExecutionJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Runs in the same database transaction as the application submit.
     */
    @Override
    @Transactional
    public UnderwritingExecution insert(UnderwritingExecution execution) {
        UnderwritingExecutionEntity entity = UnderwritingExecutionEntity.create(execution);
        return repository.saveAndFlush(entity).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UnderwritingExecution> findByLoanApplicationId(UUID loanApplicationId) {
        return repository.findByLoanApplicationId(loanApplicationId)
                .map(UnderwritingExecutionEntity::toDomain);
    }

    /**
     * Claims the next execution that is READY or has an expired lease.
     *
     * <p>It uses a short transaction and "FOR UPDATE SKIP LOCKED". If the attempt limit is
     * exceeded,
     * it returns empty and marks the record OPERATIONAL_FAILED.</p>
     */
    @Override
    @Transactional
    public Optional<UnderwritingExecution> claimNext(UnderwritingClaimRequest request) {
        UUID candidateId = repository.findClaimCandidateId(request.claimedAt())
                .orElse(null);
        if (candidateId == null) {
            return Optional.empty();
        }

        UnderwritingExecutionEntity entity = repository.findById(candidateId)
                .orElseThrow(() -> new IllegalStateException(
                        "Claimed underwriting execution was not found"));
        UnderwritingExecution claimed = entity.toDomain().claim(
                request.leaseOwner(),
                request.claimedAt(),
                request.leaseDuration(),
                request.maxAttempts());

        entity.apply(claimed);
        UnderwritingExecution stored = repository.saveAndFlush(entity).toDomain();
        if (stored.executionStatus() == UnderwritingExecutionStatus.OPERATIONAL_FAILED) {
            return Optional.empty();
        }
        return Optional.of(stored);
    }

    /**
     * Records a successful non-terminal step, moves to the next step and releases the lease.
     *
     * @throws StaleUnderwritingExecutionException if the version, step or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution checkpoint(UnderwritingStepCheckpoint checkpoint) {
        UnderwritingExecutionGuard guard = checkpoint.guard();

        UnderwritingExecution next = load(guard.underwritingExecutionId()).checkpoint(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                checkpoint.outcomeCategory(),
                checkpoint.checkpointedAt());

        int updated = repository.checkpoint(
                guard.underwritingExecutionId(),
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                UnderwritingExecutionStatus.PROCESSING,
                next.executionStatus(),
                next.currentStep(),
                next.lastOutcomeCategory(),
                next.updatedAt());

        requireUpdated(updated);
        return load(guard.underwritingExecutionId());
    }

    /**
     * Finishes the execution with a final business decision and releases the lease.
     *
     * @throws StaleUnderwritingExecutionException if the version, step or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution complete(UnderwritingExecutionCompletion completion) {
        UnderwritingExecutionGuard guard = completion.guard();

        UnderwritingExecution next = load(guard.underwritingExecutionId()).complete(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                completion.outcomeCategory(),
                completion.completedAt());
        return finish(guard, next);
    }

    /**
     * Records an internal failure without changing the loan application status. The current step
     * and a sanitized error code are kept.
     *
     * @throws StaleUnderwritingExecutionException if the version, step or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution failOperationally(UnderwritingOperationalFailure failure) {
        UnderwritingExecutionGuard guard = failure.guard();

        UnderwritingExecution next = load(guard.underwritingExecutionId()).failOperationally(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                failure.outcomeCategory(),
                failure.errorCode(),
                failure.failedAt());
        return finish(guard, next);
    }

    @Override
    @Transactional(readOnly = true)
    public long count() {
        return repository.count();
    }

    private UnderwritingExecution finish(
            UnderwritingExecutionGuard guard,
            UnderwritingExecution next) {
        int updated = repository.finish(
                guard.underwritingExecutionId(),
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                UnderwritingExecutionStatus.PROCESSING,
                next.executionStatus(),
                next.currentStep(),
                next.lastOutcomeCategory(),
                next.lastErrorCode(),
                next.updatedAt());
        requireUpdated(updated);
        return load(guard.underwritingExecutionId());
    }

    private UnderwritingExecution load(UUID executionId) {
        return repository.findById(executionId)
                .map(UnderwritingExecutionEntity::toDomain)
                .orElseThrow(() -> new IllegalStateException(
                        "Underwriting execution was not found"));
    }

    private static void requireUpdated(int updated) {
        if (updated != 1) {
            throw new StaleUnderwritingExecutionException();
        }
    }
}