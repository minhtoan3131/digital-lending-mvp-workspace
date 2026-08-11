package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port for persisting and managing the recoverable underwriting execution lifecycle.
 *
 * <p>This store saves underwriting executions, handles worker claims, and commits step transitions.
 * All state changes join the active database transaction. Claiming opens a short database
 * transaction and never performs network calls to external providers.</p>
 */
public interface UnderwritingExecutionStore {

    /**
     * Inserts a new underwriting execution intent into the database.
     *
     * @param execution the new underwriting execution to persist
     * @return the persisted underwriting execution
     */
    UnderwritingExecution insert(UnderwritingExecution execution);

    /**
     * Finds the underwriting execution associated with a specific loan application.
     *
     * @param loanApplicationId the unique ID of the loan application
     * @return an Optional containing the found execution, or empty if not found
     */
    Optional<UnderwritingExecution> findByLoanApplicationId(UUID loanApplicationId);

    /**
     * Claims the next available execution that is READY or has an expired lease.
     *
     * <p>Locks at most one eligible execution record in a short transaction, assigns the lease owner,
     * updates the lease expiration time, and increments the attempt count.</p>
     *
     * @param request request claim request specifying worker, timestamps, lease duration,
     *                and maximum consecutive claims for the current step
     * @return an Optional containing the claimed execution, or empty if no eligible work is available
     */
    Optional<UnderwritingExecution> claimNext(UnderwritingClaimRequest request);

    /**
     * Records a successful non-terminal step checkpoint and releases the active lease.
     *
     * <p>Advances the execution to the next provider step and resets its status to READY.</p>
     *
     * @param checkpoint the checkpoint details including the guard, outcome category, and time
     * @return the updated underwriting execution
     */
    UnderwritingExecution checkpoint(UnderwritingStepCheckpoint checkpoint);

    /**
     * Finalizes the underwriting execution with a terminal business decision and releases the active lease.
     *
     * <p>Sets both the execution status and current step to COMPLETED.</p>
     *
     * @param completion the completion details including the guard, final outcome category, and time
     * @return the completed underwriting execution
     */
    UnderwritingExecution complete(UnderwritingExecutionCompletion completion);

    /**
     * Records an internal operational failure and releases the active lease.
     *
     * <p>Sets the execution status to OPERATIONAL_FAILED while preserving the current step and a sanitized error code.</p>
     *
     * @param failure the failure details including the guard, outcome category, error code, and time
     * @return the updated underwriting execution
     */
    UnderwritingExecution failOperationally(UnderwritingOperationalFailure failure);

    /**
     * Counts the total number of underwriting execution records in the database.
     *
     * @return the total count of underwriting executions
     */
    long count();
}