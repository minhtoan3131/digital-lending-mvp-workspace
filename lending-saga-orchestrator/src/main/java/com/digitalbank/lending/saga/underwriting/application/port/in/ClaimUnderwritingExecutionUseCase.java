package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.util.Optional;

public interface ClaimUnderwritingExecutionUseCase {

    /**
     * A returned execution has a committed lease. Empty means no work is available.
     */
    Optional<UnderwritingExecution> claimNext(
            ClaimUnderwritingExecutionCommand command);
}
