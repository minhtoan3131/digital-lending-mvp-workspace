package com.digitalbank.lending.saga.audit.api;

/**
 * Records required security evidence before a protected operation is rejected.
 *
 * <p>The caller must start outside a database transaction. A normal return means the event is
 * committed. It makes one append attempt and does not retry.</p>
 */
public interface RecordSecurityAuditEventUseCase {

    /**
     * @throws SecurityAuditPersistenceException when the event cannot be committed
     * @throws IllegalStateException when the caller already has an active transaction
     */
    void record(RecordSecurityAuditEventCommand command);
}
