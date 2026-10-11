package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Reads an application through the load capability.
 *
 * <p>Saga remains the state and ownership authority. This service does not
 * cache a result, access a database, or retry the operation.</p>
 */
@Service
public final class GetLoanApplicationService implements GetLoanApplicationUseCase {

    private final LoadLoanApplicationPort loadPort;

    public GetLoanApplicationService(LoadLoanApplicationPort loadPort) {
        this.loadPort = loadPort;
    }

    @Override
    public GetLoanApplicationResult get(GetLoanApplicationQuery query) {
        return loadPort.load(Objects.requireNonNull(query, "query must not be null"));
    }
}
