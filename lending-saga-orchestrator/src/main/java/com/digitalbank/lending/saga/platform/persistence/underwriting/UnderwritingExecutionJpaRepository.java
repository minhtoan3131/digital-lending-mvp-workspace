package com.digitalbank.lending.saga.platform.persistence.underwriting;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for persisting and updating durable underwriting execution entities in PostgreSQL.
 *
 * <p>Provides native and JPQL queries for concurrency-safe worker claiming,
 * optimistic lock checking, and atomic step transitions.</p>
 */
interface UnderwritingExecutionJpaRepository
        extends JpaRepository<UnderwritingExecutionEntity, UUID> {

    /**
     * Finds the underwriting execution entity associated with a specific loan application.
     *
     * @param loanApplicationId the unique ID of the loan application
     * @return an Optional containing the found execution entity, or empty if not found
     */
    Optional<UnderwritingExecutionEntity> findByLoanApplicationId(UUID loanApplicationId);

    /**
     * Finds and locks at most one eligible execution ID for worker processing.
     *
     * <p>Uses "FOR UPDATE SKIP LOCKED" to select the oldest candidate record that is in READY status
     * or has an expired PROCESSING lease, avoiding worker lock contention.</p>
     *
     * @param now the current time used to check lease expiration
     * @return an Optional containing the candidate execution ID, or empty if no eligible work is available
     */
    @Query(value = """
            SELECT id
            FROM underwriting_execution
            WHERE execution_status = 'READY'
               OR (
                    execution_status = 'PROCESSING'
                    AND lease_until <= :now
               )
            ORDER BY created_at, id
            FOR UPDATE SKIP LOCKED
            LIMIT 1
            """, nativeQuery = true)
    Optional<UUID> findClaimCandidateId(@Param("now") Instant now);

    /**
     * Atomically commits a successful non-terminal step transition and releases the active lease.
     *
     * <p>Updates execution status and current step while clearing lease owner and lease time.
     * Uses a guarded WHERE clause for optimistic locking and lease ownership verification.
     * Returns 1 if successful, or 0 if the version or lease is stale.</p>
     *
     * @param executionId      the unique ID of the execution record to update
     * @param expectedVersion   the expected database version for optimistic locking
     * @param expectedStep      the step expected before transition (e.g., AML)
     * @param leaseOwner        the expected worker ID currently holding the active lease
     * @param processingStatus  the expected current status (PROCESSING)
     * @param newStatus         the new execution status after checkpoint (e.g., READY)
     * @param newStep           the next provider step to execute (e.g., CIC)
     * @param outcomeCategory   the category string describing the step result (e.g., "AML_CLEAR")
     * @param updatedAt         the timestamp when the update is recorded
     * @return the number of updated rows (1 if successful, 0 if stale or taken by another worker)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE UnderwritingExecutionEntity execution
            SET execution.executionStatus = :newStatus,
                execution.currentStep = :newStep,
                execution.leaseOwner = NULL,
                execution.leaseUntil = NULL,
                execution.attemptCount = 0,
                execution.lastOutcomeCategory = :outcomeCategory,
                execution.lastErrorCode = NULL,
                execution.updatedAt = :updatedAt,
                execution.version = execution.version + 1
            WHERE execution.id = :executionId
              AND execution.executionStatus = :processingStatus
              AND execution.currentStep = :expectedStep
              AND execution.leaseOwner = :leaseOwner
              AND execution.leaseUntil > :updatedAt
              AND execution.version = :expectedVersion
            """)
    int checkpoint(
            @Param("executionId") UUID executionId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStep") UnderwritingStep expectedStep,
            @Param("leaseOwner") String leaseOwner,
            @Param("processingStatus") UnderwritingExecutionStatus processingStatus,
            @Param("newStatus") UnderwritingExecutionStatus newStatus,
            @Param("newStep") UnderwritingStep newStep,
            @Param("outcomeCategory") String outcomeCategory,
            @Param("updatedAt") Instant updatedAt);

    /**
     * Atomically commits a final execution state (COMPLETED or OPERATIONAL_FAILED) and releases the active lease.
     *
     * <p>Updates execution status, step, outcome category, and optional error code.
     * Uses a guarded WHERE clause for optimistic locking and lease ownership verification.
     * Returns 1 if successful, or 0 if the version or lease is stale.</p>
     *
     * @param executionId      the unique ID of the execution record to update
     * @param expectedVersion   the expected database version for optimistic locking
     * @param expectedStep      the step expected before transition
     * @param leaseOwner        the expected worker ID currently holding the active lease
     * @param processingStatus  the expected current status (PROCESSING)
     * @param newStatus         the new execution status (COMPLETED or OPERATIONAL_FAILED)
     * @param newStep           the new step (COMPLETED or the failed step)
     * @param outcomeCategory   the category string describing the final result or operational issue
     * @param errorCode         the sanitized internal error code (or null if completing normally)
     * @param updatedAt         the timestamp when the update is recorded
     * @return the number of updated rows (1 if successful, 0 if stale or taken by another worker)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE UnderwritingExecutionEntity execution
            SET execution.executionStatus = :newStatus,
                execution.currentStep = :newStep,
                execution.leaseOwner = NULL,
                execution.leaseUntil = NULL,
                execution.lastOutcomeCategory = :outcomeCategory,
                execution.lastErrorCode = :errorCode,
                execution.updatedAt = :updatedAt,
                execution.version = execution.version + 1
            WHERE execution.id = :executionId
              AND execution.executionStatus = :processingStatus
              AND execution.currentStep = :expectedStep
              AND execution.leaseOwner = :leaseOwner
              AND execution.leaseUntil > :updatedAt
              AND execution.version = :expectedVersion
            """)
    int finish(
            @Param("executionId") UUID executionId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStep") UnderwritingStep expectedStep,
            @Param("leaseOwner") String leaseOwner,
            @Param("processingStatus") UnderwritingExecutionStatus processingStatus,
            @Param("newStatus") UnderwritingExecutionStatus newStatus,
            @Param("newStep") UnderwritingStep newStep,
            @Param("outcomeCategory") String outcomeCategory,
            @Param("errorCode") String errorCode,
            @Param("updatedAt") Instant updatedAt);
}