package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.util.Optional;

public interface ClaimUnderwritingExecutionUseCase {

    Optional<UnderwritingExecution> claimNext(
            ClaimUnderwritingExecutionCommand command);
}
