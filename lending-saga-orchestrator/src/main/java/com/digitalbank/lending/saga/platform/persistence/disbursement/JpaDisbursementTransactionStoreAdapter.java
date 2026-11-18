package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores disbursement transactions through JPA.
 *
 * <p>Only the "one transaction per application" unique constraint is
 * translated to {@link DuplicateDisbursementTransactionException}. Every
 * other integrity error keeps its original type, because it means a bug or
 * bad data and must not look like a normal conflict.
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
     * Looks through the cause chain for the exact constraint name.
     */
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
