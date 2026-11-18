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
 * Repository for underwriting executions, with queries for safe worker claims and guarded changes.
 */
interface UnderwritingExecutionJpaRepository
        extends JpaRepository<UnderwritingExecutionEntity, UUID> {

    Optional<UnderwritingExecutionEntity> findByLoanApplicationId(UUID loanApplicationId);

    /**
     * Finds and locks the oldest READY execution, or one with an expired PROCESSING lease.
     * It uses "FOR UPDATE SKIP LOCKED" so workers do not block each other.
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
     * Moves to the next step, resets the status to READY and releases the lease.
     * Guarded by version, step, lease owner and status. Returns 1 on success, 0 if stale.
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
     * Sets the final status (COMPLETED or OPERATIONAL_FAILED) and releases the lease.
     * Guarded by version, step, lease owner and status. Returns 1 on success, 0 if stale.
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