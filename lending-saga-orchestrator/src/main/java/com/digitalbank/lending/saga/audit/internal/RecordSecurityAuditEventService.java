package com.digitalbank.lending.saga.audit.internal;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import java.time.Clock;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Builds and records required security evidence from trusted canonical input.
 *
 * <p>The service must start outside a transaction. It creates an immutable
 * event, calls a separate short transaction, and writes a safe success log
 * only after that transaction has committed.</p>
 *
 * <p>VS-07 stores no evidence reference and uses an empty sanitized payload.
 * The service performs one append attempt and does not log raw failures.</p>
 */
@Component
final class RecordSecurityAuditEventService
        implements RecordSecurityAuditEventUseCase {

    private static final Logger log =
            LoggerFactory.getLogger(RecordSecurityAuditEventService.class);

    private final SecurityAuditTransaction transaction;
    private final IdGenerator idGenerator;
    private final Clock clock;

    RecordSecurityAuditEventService(
            SecurityAuditTransaction transaction,
            IdGenerator idGenerator,
            Clock clock) {
        this.transaction = transaction;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /**
     * Records one event and returns only after its transaction commits.
     *
     * @param command trusted canonical values with no raw request data
     * @throws SecurityAuditPersistenceException when append or commit fails
     * @throws IllegalStateException when the caller already has an active transaction
     */
    @Override
    public void record(RecordSecurityAuditEventCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Security audit recording must start outside a transaction");
        }

        SecurityAuditEvent event = new SecurityAuditEvent(
                idGenerator.newId(),
                command.eventType(),
                command.principalType(),
                command.principalId(),
                command.action(),
                command.resourceType(),
                command.resourceId(),
                command.outcome(),
                command.reasonCode(),
                command.correlationId(),
                null,
                Map.of(),
                clock.instant());

        try {
            transaction.append(event);
        } catch (RuntimeException exception) {
            throw new SecurityAuditPersistenceException(exception);
        }

        // The proxied transaction call has committed before execution reaches this line.
        log.info(
                "Security audit recorded. operation=SECURITY_AUDIT "
                        + "outcome=RECORDED eventType={} correlationId={}",
                command.eventType(),
                command.correlationId());
    }
}
