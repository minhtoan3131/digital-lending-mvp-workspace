package com.digitalbank.lending.saga.platform.persistence.audit;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Internal repository for audit inserts. Application code must use {@code
 * SecurityAuditEventStorePort}.
 */
interface SpringDataSecurityAuditEventRepository
        extends JpaRepository<SecurityAuditEventJpaEntity, UUID> {
}
