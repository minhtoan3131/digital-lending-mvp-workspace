package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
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
            if (hasNamedConstraint(exception, APPLICATION_CONSTRAINT)) {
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

    private static boolean hasNamedConstraint(Throwable exception, String expectedConstraint) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation
                    && expectedConstraint.equals(violation.getConstraintName())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
