package com.digitalbank.lending.saga.platform.persistence.disbursement;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DisbursementTransactionJpaRepository
        extends JpaRepository<DisbursementTransactionJpaEntity, UUID> {
}
