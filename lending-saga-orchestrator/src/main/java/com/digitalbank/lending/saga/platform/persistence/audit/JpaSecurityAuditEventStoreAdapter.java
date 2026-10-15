package com.digitalbank.lending.saga.platform.persistence.audit;

import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends canonical security audit events through JPA.
 *
 * <p>The adapter maps the application event to a package-private JPA entity
 * and flushes the insert so mapping and database constraint failures are
 * raised before the method returns.</p>
 *
 * <p>The adapter does not retry. A failed insert may have an uncertain
 * outcome at a wider failure boundary, and blind retry could create duplicate
 * evidence. W2 will translate persistence failures and control the required
 * short transaction.</p>
 */
@Component
class JpaSecurityAuditEventStoreAdapter implements SecurityAuditEventStorePort {

    private final SpringDataSecurityAuditEventRepository repository;

    JpaSecurityAuditEventStoreAdapter(
            SpringDataSecurityAuditEventRepository repository) {
        this.repository = repository;
    }

    /**
     * Inserts and flushes exactly one immutable event.
     *
     * @param event validated immutable security event
     */
    @Override
    @Transactional
    public void append(SecurityAuditEvent event) {
        SecurityAuditEventJpaEntity entity = SecurityAuditEventJpaEntity.from(event);
        repository.saveAndFlush(entity);
    }
}
