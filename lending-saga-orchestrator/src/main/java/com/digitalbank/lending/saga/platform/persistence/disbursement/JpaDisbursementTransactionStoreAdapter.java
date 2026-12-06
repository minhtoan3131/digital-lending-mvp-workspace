package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.platform.persistence.ConstraintViolations;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores disbursement transactions through JPA.
 *
 * <p>Only the "one transaction per application" unique constraint becomes
 * {@link DuplicateDisbursementTransactionException}. Other integrity errors keep their type,
 * because they mean a bug or bad data.</p>
 *
 * <p>A claim and a result save join the current database transaction when there is one. A result
 * save that does not match the guard returns false and changes nothing.</p>
 */
@Component
class JpaDisbursementTransactionStoreAdapter implements DisbursementTransactionStorePort {

    private static final String APPLICATION_CONSTRAINT =
            "uk_disbursement_transaction_application";

    private static final Set<DisbursementExecutionStatus> STATUSES_WAITING_FOR_CORE_RESULT =
            EnumSet.of(
                    DisbursementExecutionStatus.CORE_DISBURSING,
                    DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);

    private final DisbursementTransactionJpaRepository repository;

    JpaDisbursementTransactionStoreAdapter(DisbursementTransactionJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public DisbursementTransaction insert(DisbursementTransaction transaction) {
        DisbursementTransactionJpaEntity entity =
                DisbursementTransactionJpaEntity.create(transaction);
        try {
            return repository.saveAndFlush(entity).toDomain();
        } catch (DataIntegrityViolationException exception) {
            if (ConstraintViolations.hasConstraint(exception, APPLICATION_CONSTRAINT)) {
                throw new DuplicateDisbursementTransactionException(exception);
            }
            throw exception;
        }
    }

    /**
     * Finds and locks the candidate, then writes the lease in the same database transaction. The
     * lock lasts until that transaction ends.
     */
    @Override
    @Transactional
    public Optional<DisbursementTransaction> claimNext(DisbursementClaimRequest request) {
        return repository.findClaimCandidateId(request.claimedAt())
                .map(transactionId -> claim(transactionId, request));
    }

    @Override
    @Transactional
    public boolean recordFeeCollected(
            DisbursementExecutionGuard guard,
            String feeTransactionRef,
            Instant now) {
        DisbursementTransaction.requireFeeTransactionRef(feeTransactionRef);
        return recordResult(
                guard, DisbursementExecutionStatus.FEE_COLLECTED, feeTransactionRef, null, now);
    }

    @Override
    @Transactional
    public boolean recordFeeDeclined(
            DisbursementExecutionGuard guard,
            DisbursementFailureReason reason,
            Instant now) {
        if (reason == null) {
            throw new IllegalArgumentException("reason must not be null");
        }
        return recordResult(guard, DisbursementExecutionStatus.FAILED, null, reason, now);
    }

    @Override
    @Transactional
    public Optional<DisbursementTransaction> recordCoreDispatching(
            DisbursementExecutionGuard guard,
            UUID coreTraceNo,
            Instant now) {
        requireGuardStatus(guard, DisbursementExecutionStatus.FEE_COLLECTED);
        if (coreTraceNo == null) {
            throw new IllegalArgumentException("coreTraceNo must not be null");
        }
        int updated = repository.recordCoreDispatching(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                DisbursementExecutionStatus.CORE_DISBURSING,
                coreTraceNo,
                now);
        if (updated != 1) {
            return Optional.empty();
        }
        // The update clears the persistence context, so this read gets the saved row.
        return Optional.of(repository.findById(guard.disbursementTransactionId())
                .orElseThrow(() -> new IllegalStateException(
                        "Disbursement transaction was not found after the core dispatch save"))
                .toDomain());
    }

    @Override
    @Transactional
    public boolean recordCoreBooked(
            DisbursementExecutionGuard guard,
            String coreReferenceNo,
            Instant now) {
        requireWaitingForCoreResult(guard);
        DisbursementTransaction.requireCoreReferenceNo(coreReferenceNo);
        return recordCoreResult(
                guard, DisbursementExecutionStatus.COMPLETED, coreReferenceNo, null, now);
    }

    @Override
    @Transactional
    public boolean recordCoreOutcomeUnknown(
            DisbursementExecutionGuard guard,
            Instant nextAttemptAt,
            Instant now) {
        requireWaitingForCoreResult(guard);
        if (nextAttemptAt == null) {
            throw new IllegalArgumentException("nextAttemptAt must not be null");
        }
        return recordCoreResult(
                guard,
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
                null,
                nextAttemptAt,
                now);
    }

    @Override
    @Transactional
    public boolean recordCoreRejected(
            DisbursementExecutionGuard guard, String rejectionCode, Instant now) {
        requireWaitingForCoreResult(guard);
        DisbursementTransaction.requireCoreRejectionCode(rejectionCode);
        return repository.recordCoreRejected(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                DisbursementExecutionStatus.FEE_REFUNDING,
                rejectionCode,
                UUID.randomUUID(),
                now) == 1;
    }

    @Override
    @Transactional
    public boolean recordFeeRefunded(
            DisbursementExecutionGuard guard, String feeRefundRef, Instant now) {
        requireGuardStatus(guard, DisbursementExecutionStatus.FEE_REFUNDING);
        DisbursementTransaction.requireFeeRefundRef(feeRefundRef);
        return repository.recordFeeRefunded(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                DisbursementExecutionStatus.FAILED,
                DisbursementFailureReason.CORE_REJECTED_FEE_REFUNDED,
                feeRefundRef,
                now) == 1;
    }

    @Override
    @Transactional
    public boolean recordOperatorReview(
            DisbursementExecutionGuard guard, OperatorReviewReason reason, Instant now) {
        if (reason == null) {
            throw new IllegalArgumentException("reason must not be null");
        }
        requireGuardStatus(guard, reason.waitingStatus());
        return repository.recordOperatorReview(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                reason,
                now) == 1;
    }

    private DisbursementTransaction claim(UUID transactionId, DisbursementClaimRequest request) {
        DisbursementTransactionJpaEntity entity = repository.findById(transactionId)
                .orElseThrow(() -> new IllegalStateException(
                        "Claimed disbursement transaction was not found"));
        entity.claim(
                request.leaseOwner(),
                request.claimedAt(),
                request.claimedAt().plus(request.leaseDuration()));
        return repository.saveAndFlush(entity).toDomain();
    }

    private boolean recordResult(
            DisbursementExecutionGuard guard,
            DisbursementExecutionStatus newStatus,
            String feeTransactionRef,
            DisbursementFailureReason failureReason,
            Instant now) {
        int updated = repository.recordResult(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                newStatus,
                feeTransactionRef,
                failureReason,
                now);
        return updated == 1;
    }

    private boolean recordCoreResult(
            DisbursementExecutionGuard guard,
            DisbursementExecutionStatus newStatus,
            String coreReferenceNo,
            Instant nextAttemptAt,
            Instant now) {
        int updated = repository.recordCoreResult(
                guard.disbursementTransactionId(),
                guard.expectedVersion(),
                guard.expectedStatus(),
                guard.leaseOwner(),
                newStatus,
                coreReferenceNo,
                nextAttemptAt,
                now);
        return updated == 1;
    }

    private static void requireGuardStatus(
            DisbursementExecutionGuard guard,
            DisbursementExecutionStatus requiredStatus) {
        if (guard.expectedStatus() != requiredStatus) {
            throw new IllegalArgumentException("The guard must expect status " + requiredStatus);
        }
    }

    private static void requireWaitingForCoreResult(DisbursementExecutionGuard guard) {
        if (!STATUSES_WAITING_FOR_CORE_RESULT.contains(guard.expectedStatus())) {
            throw new IllegalArgumentException(
                    "The guard must expect CORE_DISBURSING or CORE_TIMEOUT_UNKNOWN");
        }
    }
}
