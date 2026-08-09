package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Factory component that creates initial underwriting execution intents.
 *
 * <p>It generates backend-owned unique IDs (the execution ID and the background correlation ID)
 * and creates a new {@link UnderwritingExecution} in READY status at the AML step.</p>
 */
@Component
public final class UnderwritingExecutionIntentFactory {

    private final IdGenerator idGenerator;

    /**
     * Constructs the factory with the given ID generator.
     *
     * @param idGenerator the generator used to produce unique UUIDs
     */
    public UnderwritingExecutionIntentFactory(IdGenerator idGenerator) {
        this.idGenerator = idGenerator;
    }

    /**
     * Creates a new initial underwriting execution for a loan application.
     *
     * <p>Generates two separate backend-owned UUIDs:
     * <ul>
     *   <li>Execution ID: unique primary key used for worker leases and stable provider operation references.</li>
     *   <li>Correlation ID: trace ID shared across all background provider calls (AML, CIC, eKYC, and Rule Engine).</li>
     * </ul>
     * </p>
     *
     * @param loanApplicationId the unique ID of the loan application
     * @param createdAt         the creation timestamp
     * @return a new initial {@link UnderwritingExecution} in READY status at the AML step
     */
    public UnderwritingExecution create(UUID loanApplicationId, Instant createdAt) {
        return UnderwritingExecution.initial(
                idGenerator.newId(),
                loanApplicationId,
                idGenerator.newId(),
                createdAt);
    }
}