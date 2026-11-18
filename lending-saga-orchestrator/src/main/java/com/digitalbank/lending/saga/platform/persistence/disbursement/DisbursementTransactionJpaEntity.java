package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * JPA mapping of the "disbursement_transaction" table.
 *
 * <p>This class stays inside the persistence package. Other code uses the
 * domain type {@link DisbursementTransaction}.
 */
@Entity
@Table(name = "disbursement_transaction")
class DisbursementTransactionJpaEntity extends BaseJpaEntity {

    @Column(name = "loan_application_id", nullable = false, updatable = false, unique = true)
    private UUID loanApplicationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_status", nullable = false, length = 32)
    private DisbursementExecutionStatus executionStatus;

    @Column(name = "fee_operation_id", nullable = false, updatable = false, unique = true)
    private UUID feeOperationId;

    @Column(name = "correlation_id", nullable = false, updatable = false)
    private UUID correlationId;

    protected DisbursementTransactionJpaEntity() {
        // Required by JPA.
    }

    private DisbursementTransactionJpaEntity(DisbursementTransaction transaction) {
        super(transaction.disbursementTransactionId(), transaction.createdAt());
        loanApplicationId = transaction.loanApplicationId();
        executionStatus = transaction.executionStatus();
        feeOperationId = transaction.feeOperationId();
        correlationId = transaction.correlationId();
        touch(transaction.updatedAt());
    }

    /**
     * Creates an entity for a new transaction.
     *
     * @throws IllegalArgumentException when the transaction is not new
     *         ({@code INIT} state and version 0)
     */
    static DisbursementTransactionJpaEntity create(DisbursementTransaction transaction) {
        if (transaction == null) {
            throw new IllegalArgumentException("transaction must not be null");
        }
        if (transaction.version() != 0
                || transaction.executionStatus() != DisbursementExecutionStatus.INIT) {
            throw new IllegalArgumentException(
                    "A new disbursement transaction must be INIT with version 0");
        }
        return new DisbursementTransactionJpaEntity(transaction);
    }

    DisbursementTransaction toDomain() {
        return new DisbursementTransaction(
                id(),
                loanApplicationId,
                executionStatus,
                feeOperationId,
                correlationId,
                version(),
                createdAt(),
                updatedAt());
    }
}
