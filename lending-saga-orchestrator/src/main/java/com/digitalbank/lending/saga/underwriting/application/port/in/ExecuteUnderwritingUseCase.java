package com.digitalbank.lending.saga.underwriting.application.port.in;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;

public interface ExecuteUnderwritingUseCase {

    void execute(UnderwritingExecution claimedExecution);
}
