package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;

/**
 * Executes one provider step for an already claimed underwriting execution.
 */
public interface ExecuteUnderwritingUseCase {

    /**
     * Calls the provider for the current step and stores the resulting transition.
     *
     * <p>The provider call runs outside the claim transaction. The execution
     * must still have an active lease when its result is stored.</p>
     *
     * @param claimedExecution processing execution owned by the current worker
     */
    void execute(UnderwritingExecution claimedExecution);
}
