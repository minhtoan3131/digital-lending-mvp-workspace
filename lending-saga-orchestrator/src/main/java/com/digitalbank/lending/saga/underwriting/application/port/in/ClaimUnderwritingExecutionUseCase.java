package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.util.Optional;

/**
 * Claims underwriting work through a short transaction boundary.
 */
public interface ClaimUnderwritingExecutionUseCase {

    /**
     * Claims at most one execution for the requested worker.
     *
     * <p>A returned execution has a committed lease. An empty result means
     * that no execution is currently available for this worker.</p>
     *
     * @param command validated claim settings and claim time
     * @return the claimed execution, or an empty result when no work is available
     */
    Optional<UnderwritingExecution> claimNext(
            ClaimUnderwritingExecutionCommand command);
}
