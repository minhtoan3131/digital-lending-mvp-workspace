package com.digitalbank.lending.saga.disbursement.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * One disbursement ticket for one loan application.
 *
 * <p>The ticket has no amount. The amount to pay out is the approved amount on the loan
 * application. The fee operation ID is created once and never changes. It is not the customer's
 * idempotency key.</p>
 *
 * <p>A worker holds the ticket with a lease until {@code leaseUntil}. The fee result fields stay
 * empty until the fee is collected or refused.</p>
 *
 * <p>{@code coreTraceNo} is the transfer reference sent to the core system. It is created once
 * and never changes. {@code coreReferenceNo} is the core transaction ID. It exists only when the
 * ticket is completed.</p>
 *
 * <p>{@code nextAttemptAt} is the earliest time of the next core status check. It exists only
 * when the core result is unknown.</p>
 *
 * <p>A definitive core rejection keeps the fee reference and core trace. Its rejection code and
 * refund operation ID stay on the ticket during and after the refund. The refund reference is set
 * only once the refund succeeds and the ticket fails.</p>
 *
 * <p>{@code operatorReviewReason} and {@code operatorReviewAt} are set together when automatic work
 * stopped and the ticket waits for an operator. The status does not change, and no worker holds
 * or claims the ticket while it waits.</p>
 */
public record DisbursementTransaction(
        UUID disbursementTransactionId,
        UUID loanApplicationId,
        DisbursementExecutionStatus executionStatus,
        UUID feeOperationId,
        UUID correlationId,
        String leaseOwner,
        Instant leaseUntil,
        int attemptCount,
        Instant nextAttemptAt,
        String feeTransactionRef,
        UUID coreTraceNo,
        String coreReferenceNo,
        String coreRejectionCode,
        UUID refundOperationId,
        String feeRefundRef,
        DisbursementFailureReason failureReason,
        OperatorReviewReason operatorReviewReason,
        Instant operatorReviewAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final int LEASE_OWNER_MAX_LENGTH = 128;
    public static final int FEE_TRANSACTION_REF_MAX_LENGTH = 64;
    public static final int CORE_REFERENCE_NO_MAX_LENGTH = 64;
    public static final int CORE_REJECTION_CODE_MAX_LENGTH = 32;
    public static final int FEE_REFUND_REF_MAX_LENGTH = 64;

    private static final Set<DisbursementExecutionStatus> STATUSES_AFTER_FEE = EnumSet.of(
            DisbursementExecutionStatus.FEE_COLLECTED,
            DisbursementExecutionStatus.CORE_DISBURSING,
            DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
            DisbursementExecutionStatus.FEE_REFUNDING,
            DisbursementExecutionStatus.COMPLETED);

    private static final Set<DisbursementExecutionStatus> STATUSES_AFTER_CORE_START = EnumSet.of(
            DisbursementExecutionStatus.CORE_DISBURSING,
            DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
            DisbursementExecutionStatus.FEE_REFUNDING,
            DisbursementExecutionStatus.COMPLETED);

    public DisbursementTransaction {
        requireUuidV4(disbursementTransactionId, "disbursementTransactionId");
        requireUuidV4(loanApplicationId, "loanApplicationId");
        requireUuidV4(feeOperationId, "feeOperationId");
        requireUuidV4(correlationId, "correlationId");
        requireNonNull(executionStatus, "executionStatus");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
        requireValidLease(executionStatus, leaseOwner, leaseUntil);
        if (attemptCount < 0) {
            throw new IllegalArgumentException("attemptCount must not be negative");
        }
        boolean refunded = failureReason == DisbursementFailureReason.CORE_REJECTED_FEE_REFUNDED;
        requireValidFeeResult(STATUSES_AFTER_FEE.contains(executionStatus) || refunded,
                feeTransactionRef);
        requireValidCoreTrace(STATUSES_AFTER_CORE_START.contains(executionStatus) || refunded,
                coreTraceNo);
        requireValidRefund(executionStatus == DisbursementExecutionStatus.FEE_REFUNDING || refunded,
                refunded, coreRejectionCode, refundOperationId, feeRefundRef);
        requireValidCoreReference(executionStatus, coreReferenceNo);
        requireValidFailureReason(executionStatus, failureReason);
        requireValidNextAttempt(executionStatus, nextAttemptAt);
        requireValidOperatorReview(
                executionStatus, leaseOwner, operatorReviewReason, operatorReviewAt, createdAt);
    }

    public static DisbursementTransaction initial(
            UUID disbursementTransactionId,
            UUID loanApplicationId,
            UUID feeOperationId,
            UUID correlationId,
            Instant now) {
        return new DisbursementTransaction(
                disbursementTransactionId,
                loanApplicationId,
                DisbursementExecutionStatus.INIT,
                feeOperationId,
                correlationId,
                null,
                null,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                now,
                now);
    }

    /**
     * Returns true when automatic work stopped and the ticket waits for an operator.
     */
    public boolean waitsForOperator() {
        return operatorReviewReason != null;
    }

    /**
     * Returns the value when it is a valid lease owner: not blank and at most 128 characters.
     */
    public static String requireLeaseOwner(String value) {
        if (value == null || value.isBlank() || value.length() > LEASE_OWNER_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "leaseOwner must not be blank and must have at most 128 characters");
        }
        return value;
    }

    /**
     * Returns the value when it is a valid fee transaction reference: not blank and at most 64
     * characters.
     */
    public static String requireFeeTransactionRef(String value) {
        if (value == null || value.isBlank() || value.length() > FEE_TRANSACTION_REF_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "feeTransactionRef must not be blank and must have at most 64 characters");
        }
        return value;
    }

    /**
     * Returns the value when it is a valid core reference: not blank and at most 64 characters.
     */
    public static String requireCoreReferenceNo(String value) {
        if (value == null || value.isBlank() || value.length() > CORE_REFERENCE_NO_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "coreReferenceNo must not be blank and must have at most 64 characters");
        }
        return value;
    }

    public static String requireCoreRejectionCode(String value) {
        if (value == null || value.isBlank() || value.length() > CORE_REJECTION_CODE_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "coreRejectionCode must not be blank and must have at most 32 characters");
        }
        return value;
    }

    public static String requireFeeRefundRef(String value) {
        if (value == null || value.isBlank() || value.length() > FEE_REFUND_REF_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "feeRefundRef must not be blank and must have at most 64 characters");
        }
        return value;
    }

    private static void requireValidRefund(
            boolean rejected,
            boolean refunded,
            String coreRejectionCode,
            UUID refundOperationId,
            String feeRefundRef) {
        if (rejected != (coreRejectionCode != null)) {
            throw new IllegalArgumentException(
                    "coreRejectionCode must be set if and only if Core rejected the transfer");
        }
        if (rejected != (refundOperationId != null)) {
            throw new IllegalArgumentException(
                    "refundOperationId must be set if and only if Core rejected the transfer");
        }
        if (rejected) {
            requireCoreRejectionCode(coreRejectionCode);
            requireUuidV4(refundOperationId, "refundOperationId");
        }
        if (refunded != (feeRefundRef != null)) {
            throw new IllegalArgumentException(
                    "feeRefundRef must be set if and only if the fee was refunded");
        }
        if (refunded) {
            requireFeeRefundRef(feeRefundRef);
        }
    }

    private static void requireValidLease(
            DisbursementExecutionStatus status,
            String leaseOwner,
            Instant leaseUntil) {
        if ((leaseOwner == null) != (leaseUntil == null)) {
            throw new IllegalArgumentException("leaseOwner and leaseUntil must be set together");
        }
        if (leaseOwner == null) {
            return;
        }
        requireLeaseOwner(leaseOwner);
        if (status == DisbursementExecutionStatus.FAILED
                || status == DisbursementExecutionStatus.COMPLETED) {
            throw new IllegalArgumentException("A finished transaction must not hold a lease");
        }
    }

    private static void requireValidFeeResult(boolean required, String feeTransactionRef) {
        if (feeTransactionRef != null) {
            requireFeeTransactionRef(feeTransactionRef);
        } else if (required) {
            throw new IllegalArgumentException(
                    "feeTransactionRef is required after the fee is collected");
        }
    }

    private static void requireValidCoreTrace(boolean required, UUID coreTraceNo) {
        if (required != (coreTraceNo != null)) {
            throw new IllegalArgumentException(
                    "coreTraceNo must be set if and only if the core transfer has started");
        }
        if (coreTraceNo != null) {
            requireUuidV4(coreTraceNo, "coreTraceNo");
        }
    }

    private static void requireValidCoreReference(
            DisbursementExecutionStatus status,
            String coreReferenceNo) {
        boolean completed = status == DisbursementExecutionStatus.COMPLETED;
        if (completed != (coreReferenceNo != null)) {
            throw new IllegalArgumentException(
                    "coreReferenceNo must be set if and only if the status is COMPLETED");
        }
        if (coreReferenceNo != null) {
            requireCoreReferenceNo(coreReferenceNo);
        }
    }

    private static void requireValidFailureReason(
            DisbursementExecutionStatus status,
            DisbursementFailureReason failureReason) {
        boolean failed = status == DisbursementExecutionStatus.FAILED;
        if (failed != (failureReason != null)) {
            throw new IllegalArgumentException(
                    "failureReason must be set if and only if the status is FAILED");
        }
    }

    private static void requireValidNextAttempt(
            DisbursementExecutionStatus status,
            Instant nextAttemptAt) {
        boolean unknown = status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN;
        if (unknown != (nextAttemptAt != null)) {
            throw new IllegalArgumentException(
                    "nextAttemptAt must be set if and only if the status is CORE_TIMEOUT_UNKNOWN");
        }
    }

    private static void requireValidOperatorReview(
            DisbursementExecutionStatus status,
            String leaseOwner,
            OperatorReviewReason reason,
            Instant reviewAt,
            Instant createdAt) {
        if ((reason == null) != (reviewAt == null)) {
            throw new IllegalArgumentException(
                    "operatorReviewReason and operatorReviewAt must be set together");
        }
        if (reason == null) {
            return;
        }
        if (reason.waitingStatus() != status) {
            throw new IllegalArgumentException(
                    "operatorReviewReason " + reason + " needs status " + reason.waitingStatus());
        }
        if (leaseOwner != null) {
            throw new IllegalArgumentException(
                    "A transaction that waits for an operator must not hold a lease");
        }
        if (reviewAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("operatorReviewAt must not be before createdAt");
        }
    }

    private static void requireUuidV4(UUID value, String field) {
        requireNonNull(value, field);
        if (value.version() != 4) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
    }

    private static void requireNonNull(Object value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
    }
}
