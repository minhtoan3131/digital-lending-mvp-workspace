package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;

public interface ExecuteUnderwritingUseCase {

    /**
     * Calls the provider for the current step and stores the transition.
     *
     * <p>The provider call runs outside the claim transaction. The execution must still have an
     * active
     * lease when the result is stored.</p>
     */
    void execute(UnderwritingExecution claimedExecution);
}
