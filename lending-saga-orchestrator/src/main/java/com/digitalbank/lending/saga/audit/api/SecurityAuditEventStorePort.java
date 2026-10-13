package com.digitalbank.lending.saga.audit.api;

/**
 * Appends immutable security audit events to durable storage.
 *
 * <p>This port intentionally exposes no update, delete, or query-all method.
 * Audit events are facts that the runtime application may only append.</p>
 */
public interface SecurityAuditEventStorePort {

    /**
     * Appends one validated event.
     *
     * <p>The method returns only after the persistence adapter has sent the
     * insert to the database. Transaction commit semantics are owned by the
     * application transaction component introduced in W2.</p>
     *
     * @param event validated immutable security event
     */
    void append(SecurityAuditEvent event);
}
