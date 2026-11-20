package com.digitalbank.lending.saga.platform.persistence.probe;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository of the probe table. It has no business meaning.
 */
interface PersistenceProbeJpaRepository extends JpaRepository<PersistenceProbeEntity, UUID> {

    long countByName(String name);
}