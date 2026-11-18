package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Coordinates loan application submission from the BFF to Saga.
 *
 * <p>The BFF does not create or persist application state. Saga remains the
 * state owner and the durable idempotency authority.</p>
 */
@Service
public final class SubmitLoanApplicationService implements SubmitLoanApplicationUseCase {

    private final SagaLoanApplicationSubmissionPort submissionPort;

    public SubmitLoanApplicationService(
            SagaLoanApplicationSubmissionPort submissionPort) {
        this.submissionPort = submissionPort;
    }

    @Override
    public SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command) {
        return submissionPort.submit(
                Objects.requireNonNull(command, "command must not be null")
        );
    }
}

