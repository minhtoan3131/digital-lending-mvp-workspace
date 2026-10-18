package com.digitalbank.lending.saga.audit.internal;

import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits one required security audit event in a short transaction.
 *
 * <p>The public method must be called through the Spring-managed bean.
 * Default REQUIRED propagation starts a transaction because the recording
 * service rejects callers that already have an active transaction.</p>
 *
 * <p>The component performs one append attempt and never retries.</p>
 */
@Component
class SecurityAuditTransaction {

    private final SecurityAuditEventStorePort storePort;

    SecurityAuditTransaction(SecurityAuditEventStorePort storePort) {
        this.storePort = storePort;
    }

    /**
     * Appends and commits one validated event.
     *
     * @param event immutable canonical security event
     */
    @Transactional
    public void append(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        storePort.append(event);
    }
}
