package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for disbursement transactions, with a query for safe worker claims and a guarded
 * update for results.
 */
interface DisbursementTransactionJpaRepository
        extends JpaRepository<DisbursementTransactionJpaEntity, UUID> {

    /**
     * Finds and locks the oldest transaction that waits for a step. Nobody may hold it, or its
     * lease has ended. It must be INIT, FEE_COLLECTED, CORE_DISBURSING or FEE_REFUNDING, or it
     * must be CORE_TIMEOUT_UNKNOWN with a next attempt time that has come. A transaction that
     * waits for an operator is never chosen. "FOR UPDATE SKIP
     * LOCKED" skips rows another worker has locked, so workers do not wait for each other.
     */
    @Query(value = """
            SELECT id
            FROM disbursement_transaction
            WHERE (execution_status IN ('INIT', 'FEE_COLLECTED', 'CORE_DISBURSING', 'FEE_REFUNDING')
                    OR (execution_status = 'CORE_TIMEOUT_UNKNOWN' AND next_attempt_at <= :now))
              AND (lease_until IS NULL OR lease_until <= :now)
              AND operator_review_reason IS NULL
            ORDER BY created_at, id
            FOR UPDATE SKIP LOCKED
            LIMIT 1
            """, nativeQuery = true)
    Optional<UUID> findClaimCandidateId(@Param("now") Instant now);

    /**
     * Stores a result, sets the new status and releases the lease.
     * It changes the row only when the version, status and lease owner match and the lease has not
     * ended. Returns 1 on success, 0 when the guard fails.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.executionStatus = :newStatus,
                ticket.feeTransactionRef = :feeTransactionRef,
                ticket.failureReason = :failureReason,
                ticket.leaseOwner = NULL,
                ticket.leaseUntil = NULL,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordResult(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("newStatus") DisbursementExecutionStatus newStatus,
            @Param("feeTransactionRef") String feeTransactionRef,
            @Param("failureReason") DisbursementFailureReason failureReason,
            @Param("now") Instant now);

    /**
     * Stores the core transfer reference and sets the new status. The lease is not changed.
     * It changes the row only when the version, status and lease owner match and the lease has not
     * ended. Returns 1 on success, 0 when the guard fails.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.executionStatus = :newStatus,
                ticket.coreTraceNo = :coreTraceNo,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordCoreDispatching(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("newStatus") DisbursementExecutionStatus newStatus,
            @Param("coreTraceNo") UUID coreTraceNo,
            @Param("now") Instant now);

    /**
     * Stores the core result, sets the new status and releases the lease. The core reference is
     * null when the result is not known. The next attempt time is null when the transfer is
     * booked. The fee reference is not touched. The guard is the same as in
     * {@code recordCoreDispatching}.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.executionStatus = :newStatus,
                ticket.coreReferenceNo = :coreReferenceNo,
                ticket.nextAttemptAt = :nextAttemptAt,
                ticket.leaseOwner = NULL,
                ticket.leaseUntil = NULL,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordCoreResult(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("newStatus") DisbursementExecutionStatus newStatus,
            @Param("coreReferenceNo") String coreReferenceNo,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.executionStatus = :newStatus,
                ticket.coreRejectionCode = :rejectionCode,
                ticket.refundOperationId = :refundOperationId,
                ticket.nextAttemptAt = NULL,
                ticket.leaseOwner = NULL,
                ticket.leaseUntil = NULL,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordCoreRejected(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("newStatus") DisbursementExecutionStatus newStatus,
            @Param("rejectionCode") String rejectionCode,
            @Param("refundOperationId") UUID refundOperationId,
            @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.executionStatus = :newStatus,
                ticket.failureReason = :failureReason,
                ticket.feeRefundRef = :feeRefundRef,
                ticket.leaseOwner = NULL,
                ticket.leaseUntil = NULL,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordFeeRefunded(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("newStatus") DisbursementExecutionStatus newStatus,
            @Param("failureReason") DisbursementFailureReason failureReason,
            @Param("feeRefundRef") String feeRefundRef,
            @Param("now") Instant now);

    /**
     * Stops automatic work: stores the operator review reason and time, keeps the status and
     * releases the lease. The guard is the same as for a result save.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE DisbursementTransactionJpaEntity ticket
            SET ticket.operatorReviewReason = :reason,
                ticket.operatorReviewAt = :now,
                ticket.leaseOwner = NULL,
                ticket.leaseUntil = NULL,
                ticket.updatedAt = :now,
                ticket.version = ticket.version + 1
            WHERE ticket.id = :ticketId
              AND ticket.version = :expectedVersion
              AND ticket.executionStatus = :expectedStatus
              AND ticket.leaseOwner = :leaseOwner
              AND ticket.leaseUntil > :now
            """)
    int recordOperatorReview(
            @Param("ticketId") UUID ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("expectedStatus") DisbursementExecutionStatus expectedStatus,
            @Param("leaseOwner") String leaseOwner,
            @Param("reason") OperatorReviewReason reason,
            @Param("now") Instant now);

    /**
     * Reads only the ID of the transaction of one application. The unique constraint on
     * {@code loan_application_id} allows at most one row.
     */
    @Query("""
            SELECT ticket.id
            FROM DisbursementTransactionJpaEntity ticket
            WHERE ticket.loanApplicationId = :loanApplicationId
            """)
    Optional<UUID> findIdByLoanApplicationId(@Param("loanApplicationId") UUID loanApplicationId);
}
