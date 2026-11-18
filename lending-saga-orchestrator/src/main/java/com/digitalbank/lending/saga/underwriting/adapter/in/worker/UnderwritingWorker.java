package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.in.ExecuteUnderwritingUseCase;
import com.digitalbank.lending.saga.underwriting.domain.StaleUnderwritingExecutionException;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Polls and runs durable underwriting work in bounded batches.
 *
 * <p>The worker claims one execution right before it processes it. It does not claim a full batch
 * first, because queued executions could lose their leases before their provider calls start.
 * Polling runs do not overlap in one instance. A failed item does not stop the next items. A claim
 * failure stops only the current run.</p>
 */
@Component
@ConditionalOnProperty(
        prefix = "digital-lending.saga.underwriting-worker",
        name = "enabled",
        havingValue = "true")
public final class UnderwritingWorker {

    private final ClaimUnderwritingExecutionUseCase claimUseCase;
    private final ExecuteUnderwritingUseCase executeUseCase;
    private final Clock clock;
    private final UnderwritingWorkerProperties properties;

    private static final Logger LOGGER =
            LoggerFactory.getLogger(UnderwritingWorker.class);

    private final AtomicBoolean polling = new AtomicBoolean(false);

    private final AtomicBoolean acceptingWork = new AtomicBoolean(true);

    public UnderwritingWorker(
            ClaimUnderwritingExecutionUseCase claimUseCase,
            ExecuteUnderwritingUseCase executeUseCase,
            UnderwritingWorkerProperties properties,
            Clock clock) {
        this.claimUseCase = claimUseCase;
        this.executeUseCase = executeUseCase;
        this.properties = properties;
        this.clock = clock;
    }


    @Scheduled(
            fixedDelayString = "${digital-lending.saga.underwriting-worker.polling-interval}")
    public void poll() {
        if (!acceptingWork.get() || !polling.compareAndSet(false, true)) {
            return;
        }
        try {
            for (int index = 0; index < properties.batchSize(); index++) {
                if (!acceptingWork.get()) {
                    break;
                }
                Optional<UnderwritingExecution> claimed;

                try {
                    claimed =
                            claimUseCase.claimNext(
                                    new ClaimUnderwritingExecutionCommand(
                                            properties.workerId(),
                                            Instant.now(clock),
                                            properties.leaseDuration(),
                                            properties.maxAttempts()));
                } catch (RuntimeException exception) {
                    LOGGER.error(
                            "Underwriting claim failed; polling run stopped. failureType={}",
                            exception.getClass().getSimpleName());

                    break;
                }

                if (claimed.isEmpty()) {
                    break;
                }

                executeOne(claimed.orElseThrow());
            }

        } finally {
            polling.set(false);
        }
    }

    /**
     * A stale result is ignored. Other failures can be recovered after the lease expires.
     */
    private void executeOne(UnderwritingExecution execution) {
        String correlationId = execution.correlationId().toString();

        CorrelationContext.set(correlationId);
        MDC.put(CorrelationContext.MDC_KEY, correlationId);

        try {
            executeUseCase.execute(execution);
        } catch (StaleUnderwritingExecutionException exception) {
            LOGGER.info(
                    "Underwriting result was not committed because the claim became stale. "
                            + "applicationId={}, executionId={}, step={}, correlationId={}",
                    execution.loanApplicationId(),
                    execution.underwritingExecutionId(),
                    execution.currentStep(),
                    execution.correlationId());
        } catch (RuntimeException exception) {
            LOGGER.error(
                    "Underwriting execution failed and remains recoverable. "
                            + "applicationId={}, executionId={}, step={}, correlationId={}, "
                            + "failureType={}",
                    execution.loanApplicationId(),
                    execution.underwritingExecutionId(),
                    execution.currentStep(),
                    execution.correlationId(),
                    exception.getClass().getSimpleName());
        } finally {
            MDC.remove(CorrelationContext.MDC_KEY);
            CorrelationContext.clear();
        }
    }

    /**
     * Stops new claims when shutdown begins. The current execution may finish.
     */
    @EventListener(ContextClosedEvent.class)
    public void stopAcceptingWork() {
        acceptingWork.set(false);
    }

}
