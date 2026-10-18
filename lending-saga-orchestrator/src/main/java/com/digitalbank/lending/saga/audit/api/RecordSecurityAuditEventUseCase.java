package com.digitalbank.lending.saga.audit.api;

/**
 * Records required security evidence before a protected operation is rejected.
 *
 * <p>The caller must start outside a database transaction. A successful
 * return means the event has committed to durable storage. The operation
 * performs one append attempt and does not retry.</p>
 */
public interface RecordSecurityAuditEventUseCase {

    /**
     * Records one required security audit event.
     *
     * @param command trusted canonical audit input
     * @throws SecurityAuditPersistenceException when the event cannot be committed
     * @throws IllegalStateException when the caller already has an active transaction
     */
    void record(RecordSecurityAuditEventCommand command);
}
