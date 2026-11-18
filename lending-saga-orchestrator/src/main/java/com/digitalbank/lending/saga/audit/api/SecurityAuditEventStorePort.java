package com.digitalbank.lending.saga.audit.api;

/**
 * Appends immutable security audit events to durable storage.
 *
 * <p>This port has no update, delete or query-all method. Audit events are append-only.</p>
 */
public interface SecurityAuditEventStorePort {

    /**
     * The transaction commit is owned by the application transaction component.
     */
    void append(SecurityAuditEvent event);
}
