package com.digitalbank.lending.saga.platform.persistence.probe;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for technical persistence probe entities.
 *
 * <p>This repository is used only by the Saga persistence foundation.
 * It proves that Saga can read and write rows through Spring Data JPA
 * with PostgreSQL.
 *
 * <p>This repository must not be used for real business records such as
 * loan applications, disbursements, idempotency records, outbox records,
 * DLQ records, or audit records.
 */
interface PersistenceProbeJpaRepository extends JpaRepository<PersistenceProbeEntity, UUID> {

    /**
     * Counts probe rows with the given name.
     *
     * <p>This method is used by tests to check committed and rolled back
     * database changes.
     *
     * @param name the probe name
     * @return the number of probe rows with the given name
     */
    long countByName(String name);
}