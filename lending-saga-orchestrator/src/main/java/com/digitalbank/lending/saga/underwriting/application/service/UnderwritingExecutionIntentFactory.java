package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Creates the first underwriting execution: status READY at the AML step.
 *
 * <p>It creates two IDs: the execution ID (also used for lease and provider references) and the
 * correlation ID shared by all background provider calls.</p>
 */
@Component
public final class UnderwritingExecutionIntentFactory {

    private final IdGenerator idGenerator;

    public UnderwritingExecutionIntentFactory(IdGenerator idGenerator) {
        this.idGenerator = idGenerator;
    }

    public UnderwritingExecution create(UUID loanApplicationId, Instant createdAt) {
        return UnderwritingExecution.initial(
                idGenerator.newId(),
                loanApplicationId,
                idGenerator.newId(),
                createdAt);
    }
}