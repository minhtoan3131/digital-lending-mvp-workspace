package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Polls and runs disbursement work in bounded batches.
 *
 * <p>The worker claims one transaction right before it processes it. It does not claim a full
 * batch first, because a queued transaction could lose its lease before its turn. Polling runs do
 * not overlap in one instance. A failed transaction does not stop the next ones. A claim failure
 * stops only the current run.</p>
 *
 * <p>When a step needs a retry, such as an unconfirmed refund, the transaction keeps its last
 * saved status. A new claim after the lease ends picks it up again.</p>
 */
@Component
@ConditionalOnProperty(
        prefix = "digital-lending.saga.disbursement-worker",
        name = "enabled",
        havingValue = "true")
public final class DisbursementWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(DisbursementWorker.class);

    private final ClaimDisbursementTransactionUseCase claimUseCase;
    private final ExecuteDisbursementUseCase executeUseCase;
    private final DisbursementWorkerProperties properties;
    private final Clock clock;

    private final AtomicBoolean polling = new AtomicBoolean(false);
    private final AtomicBoolean acceptingWork = new AtomicBoolean(true);

    public DisbursementWorker(
            ClaimDisbursementTransactionUseCase claimUseCase,
            ExecuteDisbursementUseCase executeUseCase,
            DisbursementWorkerProperties properties,
            Clock clock) {
        this.claimUseCase = claimUseCase;
        this.executeUseCase = executeUseCase;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${digital-lending.saga.disbursement-worker.polling-interval}")
    public void poll() {
        if (!acceptingWork.get() || !polling.compareAndSet(false, true)) {
            return;
        }
        try {
            for (int index = 0; index < properties.batchSize(); index++) {
                if (!acceptingWork.get()) {
                    break;
                }
                Optional<DisbursementTransaction> claimed;
                try {
                    claimed = claimUseCase.claimNext(new ClaimDisbursementTransactionCommand(
                            properties.workerId(),
                            Instant.now(clock),
                            properties.leaseDuration()));
                } catch (RuntimeException exception) {
                    LOGGER.error("Disbursement claim failed. The polling run stops. "
                            + "failureType={}", exception.getClass().getSimpleName());
                    break;
                }
                if (claimed.isEmpty()) {
                    break;
                }
                executeOne(claimed.get());
            }
        } finally {
            polling.set(false);
        }
    }

    /**
     * Stops new claims when shutdown begins. The current transaction may finish.
     */
    @EventListener(ContextClosedEvent.class)
    public void stopAcceptingWork() {
        acceptingWork.set(false);
    }

    /**
     * A stale result is ignored. Any other failure can be recovered after the lease ends.
     */
    private void executeOne(DisbursementTransaction ticket) {
        String correlationId = ticket.correlationId().toString();
        CorrelationContext.set(correlationId);
        MDC.put(CorrelationContext.MDC_KEY, correlationId);
        try {
            executeUseCase.execute(ticket);
        } catch (StaleDisbursementTransactionException exception) {
            LOGGER.info("The result was not saved because the claim is no longer current. "
                            + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}",
                    ticket.loanApplicationId(),
                    ticket.disbursementTransactionId(),
                    ticket.correlationId(),
                    ticket.executionStatus());
        } catch (RuntimeException exception) {
            LOGGER.error("Disbursement failed and stays recoverable. "
                            + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}, "
                            + "failureType={}",
                    ticket.loanApplicationId(),
                    ticket.disbursementTransactionId(),
                    ticket.correlationId(),
                    ticket.executionStatus(),
                    exception.getClass().getSimpleName());
        } finally {
            MDC.remove(CorrelationContext.MDC_KEY);
            CorrelationContext.clear();
        }
    }
}
