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
 * JPA implementation of the {@link UnderwritingExecutionStore} outbound port.
 *
 * <p>Manages durable underwriting execution records in PostgreSQL. Handles initial intent
 * insertion, concurrency-safe worker claims, step checkpoints, and terminal outcome transitions
 * using guarded database updates.</p>
 */
@Component
class JpaUnderwritingExecutionStore implements UnderwritingExecutionStore {

    private final UnderwritingExecutionJpaRepository repository;

    /**
     * Constructs the store with the given JPA repository.
     *
     * @param repository the Spring Data JPA repository for underwriting execution entities
     */
    JpaUnderwritingExecutionStore(UnderwritingExecutionJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Inserts a new underwriting execution intent into the database.
     *
     * <p>Called during application submission within the same database transaction.</p>
     *
     * @param execution the new domain execution model to persist
     * @return the persisted underwriting execution domain model
     */
    @Override
    @Transactional
    public UnderwritingExecution insert(UnderwritingExecution execution) {
        // Convert Domain Model to JPA Entity and persist to PostgreSQL
        UnderwritingExecutionEntity entity = UnderwritingExecutionEntity.create(execution);
        return repository.saveAndFlush(entity).toDomain();
    }

    /**
     * Finds the underwriting execution associated with a specific loan application.
     *
     * @param loanApplicationId the unique ID of the loan application
     * @return an Optional containing the found execution domain model, or empty if not found
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<UnderwritingExecution> findByLoanApplicationId(UUID loanApplicationId) {
        return repository.findByLoanApplicationId(loanApplicationId)
                .map(UnderwritingExecutionEntity::toDomain);
    }

    /**
     * Claims the next available execution record that is READY or has an expired lease.
     *
     * <p>Uses a short transaction with "FOR UPDATE SKIP LOCKED" to find a candidate ID,
     * updates the lease details in the domain model, and saves the updated entity.
     * If the attempt limit is exceeded, the claim returns empty and marks the record as OPERATIONAL_FAILED.</p>
     *
     * @param request claim request specifying worker, timestamps, lease duration,
     *               and maximum consecutive claims for the current step
     * @return an Optional containing the claimed execution, or empty if no eligible work is found
     */
    @Override
    @Transactional
    public Optional<UnderwritingExecution> claimNext(UnderwritingClaimRequest request) {
        // Step 1: Find an eligible candidate ID (READY or expired lease)
        UUID candidateId = repository.findClaimCandidateId(request.claimedAt())
                .orElse(null);
        if (candidateId == null) {
            return Optional.empty();
        }

        // Step 2: Fetch the entity and apply the claim logic in domain
        UnderwritingExecutionEntity entity = repository.findById(candidateId)
                .orElseThrow(() -> new IllegalStateException(
                        "Claimed underwriting execution was not found"));
        UnderwritingExecution claimed = entity.toDomain().claim(
                request.leaseOwner(),
                request.claimedAt(),
                request.leaseDuration(),
                request.maxAttempts());

        // Step 3: Save the claimed state back to database
        entity.apply(claimed);
        UnderwritingExecution stored = repository.saveAndFlush(entity).toDomain();
        if (stored.executionStatus() == UnderwritingExecutionStatus.OPERATIONAL_FAILED) {
            return Optional.empty();
        }
        return Optional.of(stored);
    }

    /**
     * Records a successful non-terminal step checkpoint and releases the active lease.
     *
     * <p>Calculates the next step in memory and performs a guarded UPDATE query.
     * Advances the step and resets the execution status back to READY.</p>
     *
     * @param checkpoint the step checkpoint request containing guard, outcome category, and time
     * @return the updated underwriting execution domain model
     * @throws StaleUnderwritingExecutionException if the version, step, or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution checkpoint(UnderwritingStepCheckpoint checkpoint) {
        UnderwritingExecutionGuard guard = checkpoint.guard();

        // Calculate the next domain state in memory
        UnderwritingExecution next = load(guard.underwritingExecutionId()).checkpoint(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                checkpoint.outcomeCategory(),
                checkpoint.checkpointedAt());

        // Execute a guarded UPDATE query in the database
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

        // Ensure optimistic locking / lease guard was respected
        requireUpdated(updated);
        return load(guard.underwritingExecutionId());
    }

    /**
     * Finalizes the underwriting execution with a terminal business decision (e.g., APPROVED or REJECTED).
     *
     * <p>Sets both status and step to COMPLETED, clears lease details, and commits using a guarded UPDATE query.</p>
     *
     * @param completion the completion request containing guard, outcome category, and time
     * @return the completed underwriting execution domain model
     * @throws StaleUnderwritingExecutionException if the version, step, or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution complete(UnderwritingExecutionCompletion completion) {
        UnderwritingExecutionGuard guard = completion.guard();

        // Calculate the completed state in memory
        UnderwritingExecution next = load(guard.underwritingExecutionId()).complete(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                completion.outcomeCategory(),
                completion.completedAt());
        return finish(guard, next);
    }

    /**
     * Records an internal operational failure without changing the loan application status.
     *
     * <p>Sets execution status to OPERATIONAL_FAILED while preserving the current step and a sanitized error code.</p>
     *
     * @param failure the failure request containing guard, outcome category, error code, and time
     * @return the updated underwriting execution domain model
     * @throws StaleUnderwritingExecutionException if the version, step, or lease owner guard fails
     */
    @Override
    @Transactional
    public UnderwritingExecution failOperationally(UnderwritingOperationalFailure failure) {
        UnderwritingExecutionGuard guard = failure.guard();

        // Calculate the operational failure state in memory
        UnderwritingExecution next = load(guard.underwritingExecutionId()).failOperationally(
                guard.expectedVersion(),
                guard.expectedStep(),
                guard.leaseOwner(),
                failure.outcomeCategory(),
                failure.errorCode(),
                failure.failedAt());
        return finish(guard, next);
    }

    /**
     * Counts the total number of underwriting execution records in the database.
     *
     * @return the total count of underwriting execution entities
     */
    @Override
    @Transactional(readOnly = true)
    public long count() {
        return repository.count();
    }

    /**
     * Helper method to execute a guarded UPDATE query for terminal execution states.
     *
     * @param guard the guard details used to verify DB version, step, and lease owner
     * @param next  the calculated target execution domain model
     * @return the reloaded updated execution domain model
     */
    private UnderwritingExecution finish(
            UnderwritingExecutionGuard guard,
            UnderwritingExecution next) {
        // Execute guarded UPDATE for terminal states (COMPLETED or OPERATIONAL_FAILED)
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

    /**
     * Helper method to load an execution entity by ID and convert it to a domain model.
     *
     * @param executionId the unique ID of the underwriting execution
     * @return the found execution domain model
     * @throws IllegalStateException if the execution record is not found
     */
    private UnderwritingExecution load(UUID executionId) {
        return repository.findById(executionId)
                .map(UnderwritingExecutionEntity::toDomain)
                .orElseThrow(() -> new IllegalStateException(
                        "Underwriting execution was not found"));
    }

    /**
     * Helper method to verify that exactly one database row was updated by a guarded UPDATE query.
     *
     * @param updated the number of rows updated by the database query
     * @throws StaleUnderwritingExecutionException if the updated row count is not 1
     */
    private static void requireUpdated(int updated) {
        // If 0 rows were updated, someone else changed the execution first
        if (updated != 1) {
            throw new StaleUnderwritingExecutionException();
        }
    }
}