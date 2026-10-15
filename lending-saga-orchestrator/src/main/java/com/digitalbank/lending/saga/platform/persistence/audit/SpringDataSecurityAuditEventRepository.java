package com.digitalbank.lending.saga.platform.persistence.audit;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Internal Spring Data repository for security audit event inserts.
 *
 * <p>The interface is package-private. Application code must use
 * {@code SecurityAuditEventStorePort}, which exposes append only.</p>
 */
interface SpringDataSecurityAuditEventRepository
        extends JpaRepository<SecurityAuditEventJpaEntity, UUID> {
}
