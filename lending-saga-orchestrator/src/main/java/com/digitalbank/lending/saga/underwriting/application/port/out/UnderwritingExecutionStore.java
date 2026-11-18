package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists and manages the recoverable underwriting execution.
 *
 * <p>State changes join the active transaction. Claiming opens a short transaction and never calls
 * external providers.</p>
 */
public interface UnderwritingExecutionStore {

    UnderwritingExecution insert(UnderwritingExecution execution);

    Optional<UnderwritingExecution> findByLoanApplicationId(UUID loanApplicationId);

    /**
     * Locks at most one eligible execution in a short transaction, sets the lease owner and expiry,
     * and increases the attempt count.
     */
    Optional<UnderwritingExecution> claimNext(UnderwritingClaimRequest request);

    /**
     * Records a successful non-terminal step, moves to the next step (status READY) and releases
     * the lease.
     */
    UnderwritingExecution checkpoint(UnderwritingStepCheckpoint checkpoint);

    /**
     * Sets the status and step to COMPLETED and releases the lease.
     */
    UnderwritingExecution complete(UnderwritingExecutionCompletion completion);

    /**
     * Sets OPERATIONAL_FAILED and keeps the current step and a sanitized error code. Releases the
     * lease.
     */
    UnderwritingExecution failOperationally(UnderwritingOperationalFailure failure);

    long count();
}