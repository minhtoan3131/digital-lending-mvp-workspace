package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of the "disbursement_transaction" table. Other code uses {@link
 * DisbursementTransaction}.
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

    @Column(name = "lease_owner", length = 128)
    private String leaseOwner;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "fee_transaction_ref", length = 64)
    private String feeTransactionRef;

    @Column(name = "core_trace_no", unique = true)
    private UUID coreTraceNo;

    @Column(name = "core_reference_no", length = 64)
    private String coreReferenceNo;

    @Column(name = "core_rejection_code",
            length = DisbursementTransaction.CORE_REJECTION_CODE_MAX_LENGTH)
    private String coreRejectionCode;

    @Column(name = "refund_operation_id", unique = true)
    private UUID refundOperationId;

    @Column(name = "fee_refund_ref", length = DisbursementTransaction.FEE_REFUND_REF_MAX_LENGTH)
    private String feeRefundRef;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason", length = 64)
    private DisbursementFailureReason failureReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "operator_review_reason", length = 32)
    private OperatorReviewReason operatorReviewReason;

    @Column(name = "operator_review_at")
    private Instant operatorReviewAt;

    protected DisbursementTransactionJpaEntity() {
        // Required by JPA.
    }

    private DisbursementTransactionJpaEntity(DisbursementTransaction transaction) {
        super(transaction.disbursementTransactionId(), transaction.createdAt());
        loanApplicationId = transaction.loanApplicationId();
        executionStatus = transaction.executionStatus();
        feeOperationId = transaction.feeOperationId();
        correlationId = transaction.correlationId();
        leaseOwner = transaction.leaseOwner();
        leaseUntil = transaction.leaseUntil();
        attemptCount = transaction.attemptCount();
        nextAttemptAt = transaction.nextAttemptAt();
        feeTransactionRef = transaction.feeTransactionRef();
        coreTraceNo = transaction.coreTraceNo();
        coreReferenceNo = transaction.coreReferenceNo();
        coreRejectionCode = transaction.coreRejectionCode();
        refundOperationId = transaction.refundOperationId();
        feeRefundRef = transaction.feeRefundRef();
        failureReason = transaction.failureReason();
        operatorReviewReason = transaction.operatorReviewReason();
        operatorReviewAt = transaction.operatorReviewAt();
        touch(transaction.updatedAt());
    }

    /**
     * @throws IllegalArgumentException when the transaction is not new ({@code INIT} state and
     *     version 0)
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

    /**
     * Gives the lease to a worker and counts the attempt. JPA raises the version on flush.
     */
    void claim(String owner, Instant claimedAt, Instant leaseEnd) {
        leaseOwner = owner;
        leaseUntil = leaseEnd;
        attemptCount++;
        touch(claimedAt);
    }

    DisbursementTransaction toDomain() {
        return new DisbursementTransaction(
                id(),
                loanApplicationId,
                executionStatus,
                feeOperationId,
                correlationId,
                leaseOwner,
                leaseUntil,
                attemptCount,
                nextAttemptAt,
                feeTransactionRef,
                coreTraceNo,
                coreReferenceNo,
                coreRejectionCode,
                refundOperationId,
                feeRefundRef,
                failureReason,
                operatorReviewReason,
                operatorReviewAt,
                version(),
                createdAt(),
                updatedAt());
    }
}
