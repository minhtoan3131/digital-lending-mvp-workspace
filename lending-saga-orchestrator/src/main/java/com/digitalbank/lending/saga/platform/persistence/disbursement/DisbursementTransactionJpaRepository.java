package com.digitalbank.lending.saga.platform.persistence.disbursement;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for disbursement transactions.
 */
interface DisbursementTransactionJpaRepository
        extends JpaRepository<DisbursementTransactionJpaEntity, UUID> {
}
