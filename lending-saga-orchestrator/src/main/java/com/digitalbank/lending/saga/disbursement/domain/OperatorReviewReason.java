package com.digitalbank.lending.saga.disbursement.domain;

/**
 * Why a disbursement transaction stopped automatic work and waits for an operator.
 *
 * <p>The flag never changes the execution status. The status still shows the step where the work
 * stopped, so an operator can check the real outcome with the other system. Each reason can happen
 * in exactly one status, given by {@link #waitingStatus()}.</p>
 */
public enum OperatorReviewReason {

    /** The core result is still unknown after the deadline for automatic status checks. */
    CORE_OUTCOME_UNRESOLVED(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN),

    /** The fee refund is still unconfirmed after the deadline for automatic retries. */
    FEE_REFUND_UNCONFIRMED(DisbursementExecutionStatus.FEE_REFUNDING),

    /** The fee service refused the refund request itself, so the same request cannot succeed. */
    FEE_REFUND_REQUEST_REJECTED(DisbursementExecutionStatus.FEE_REFUNDING);

    private final DisbursementExecutionStatus waitingStatus;

    OperatorReviewReason(DisbursementExecutionStatus waitingStatus) {
        this.waitingStatus = waitingStatus;
    }

    public DisbursementExecutionStatus waitingStatus() {
        return waitingStatus;
    }
}
