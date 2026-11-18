package com.digitalbank.lending.saga.platform.persistence.audit;

import com.digitalbank.lending.saga.audit.api.SecurityAuditEvent;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventStorePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends security audit events through JPA.
 *
 * <p>It flushes the insert, so mapping and constraint failures are raised before it returns. It
 * does
 * not retry, because a blind retry could create duplicate evidence.</p>
 */
@Component
class JpaSecurityAuditEventStoreAdapter implements SecurityAuditEventStorePort {

    private final SpringDataSecurityAuditEventRepository repository;

    JpaSecurityAuditEventStoreAdapter(
            SpringDataSecurityAuditEventRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void append(SecurityAuditEvent event) {
        SecurityAuditEventJpaEntity entity = SecurityAuditEventJpaEntity.from(event);
        repository.saveAndFlush(entity);
    }
}
