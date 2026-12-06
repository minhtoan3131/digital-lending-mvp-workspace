package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface DisbursementTransactionStorePort {

    /**
     * Inserts a new transaction and writes it to the database at once. It joins the current
     * database transaction when there is one.
     *
     * @throws DuplicateDisbursementTransactionException when the loan application already has a
     * transaction
     */
    DisbursementTransaction insert(DisbursementTransaction transaction);

    /**
     * Gives the oldest transaction that waits for a step to a worker, or returns empty. A
     * transaction waits when nobody holds it or its lease has ended, and one of these is true:
     *
     * <ul>
     * <li>its status is INIT, FEE_COLLECTED, CORE_DISBURSING or FEE_REFUNDING;</li>
     * <li>its status is CORE_TIMEOUT_UNKNOWN and its next attempt time has come.</li>
     * </ul>
     *
     * <p>A transaction that waits for an operator is never given to a worker.</p>
     *
     * <p>A transaction that another worker is claiming now is skipped, not waited for. The result
     * has the new lease owner, lease end, attempt count and version. The next attempt time does
     * not change.</p>
     */
    Optional<DisbursementTransaction> claimNext(DisbursementClaimRequest request);

    /**
     * Stores the fee reference, sets the status to FEE_COLLECTED and releases the lease.
     *
     * @return false, with no change, when the worker has lost the lease or the guard no longer
     * matches the row
     */
    boolean recordFeeCollected(
            DisbursementExecutionGuard guard,
            String feeTransactionRef,
            Instant now);

    /**
     * Stores the failure reason, sets the status to FAILED and releases the lease.
     *
     * @return false, with no change, when the worker has lost the lease or the guard no longer
     * matches the row
     */
    boolean recordFeeDeclined(
            DisbursementExecutionGuard guard,
            DisbursementFailureReason reason,
            Instant now);

    /**
     * Stores the core transfer reference and sets the status to CORE_DISBURSING. The worker keeps
     * the lease.
     *
     * <p>The guard must expect FEE_COLLECTED. The caller creates the reference and sends it to the
     * core system only after this save is committed.</p>
     *
     * @return the transaction as saved, or empty, with no change, when the worker has lost the
     * lease or the guard no longer matches the row
     * @throws IllegalArgumentException when the guard does not expect FEE_COLLECTED
     */
    Optional<DisbursementTransaction> recordCoreDispatching(
            DisbursementExecutionGuard guard,
            UUID coreTraceNo,
            Instant now);

    /**
     * Stores the core reference, sets the status to COMPLETED and releases the lease. It clears
     * the next attempt time.
     *
     * <p>The guard must expect CORE_DISBURSING or CORE_TIMEOUT_UNKNOWN.</p>
     *
     * @return false, with no change, when the worker has lost the lease or the guard no longer
     * matches the row
     * @throws IllegalArgumentException when the guard expects another status
     */
    boolean recordCoreBooked(
            DisbursementExecutionGuard guard,
            String coreReferenceNo,
            Instant now);

    /**
     * Sets the status to CORE_TIMEOUT_UNKNOWN, stores the next attempt time and releases the
     * lease.
     *
     * <p>The guard must expect CORE_DISBURSING or CORE_TIMEOUT_UNKNOWN.</p>
     *
     * @return false, with no change, when the worker has lost the lease or the guard no longer
     * matches the row
     * @throws IllegalArgumentException when the guard expects another status or
     * {@code nextAttemptAt} is null
     */
    boolean recordCoreOutcomeUnknown(
            DisbursementExecutionGuard guard,
            Instant nextAttemptAt,
            Instant now);

    /**
     * Starts the refund after a definitive core rejection. Creates the refund operation ID,
     * clears the next core check time and releases the lease.
     *
     * @return false when the row no longer matches the guard or the lease has ended
     * @throws IllegalArgumentException when the guard does not expect a pending core result or
     * the rejection code is invalid
     */
    boolean recordCoreRejected(DisbursementExecutionGuard guard, String rejectionCode, Instant now);

    /**
     * Fails the ticket after the fee has been refunded. Keeps its refund operation ID and
     * releases the lease.
     *
     * @return false when the row no longer matches the guard or the lease has ended
     * @throws IllegalArgumentException when the guard does not expect FEE_REFUNDING or the
     * refund reference is invalid
     */
    boolean recordFeeRefunded(DisbursementExecutionGuard guard, String feeRefundRef, Instant now);

    /**
     * Stops automatic work on the ticket and leaves it for an operator. Stores the reason and the
     * time, keeps the status and every saved reference, and releases the lease. Workers do not
     * claim the ticket again until an operator clears the reason.
     *
     * @return false, with no change, when the worker has lost the lease or the guard no longer
     * matches the row
     * @throws IllegalArgumentException when the reason is null or the guard does not expect the
     * status of the reason
     */
    boolean recordOperatorReview(
            DisbursementExecutionGuard guard, OperatorReviewReason reason, Instant now);
}
