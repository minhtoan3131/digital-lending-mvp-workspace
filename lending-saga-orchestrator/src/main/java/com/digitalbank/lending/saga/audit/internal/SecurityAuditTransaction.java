package com.digitalbank.lending.saga.audit.internal;

import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits one security audit event in a short transaction.
 *
 * <p>Call it through the Spring bean so the default REQUIRED propagation starts the transaction. It
 * makes one append attempt and never retries.</p>
 */
@Component
class SecurityAuditTransaction {

    private final SecurityAuditEventStorePort storePort;

    SecurityAuditTransaction(SecurityAuditEventStorePort storePort) {
        this.storePort = storePort;
    }

    @Transactional
    public void append(SecurityAuditEvent event) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        storePort.append(event);
    }
}
