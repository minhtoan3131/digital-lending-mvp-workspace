package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for the Simulator persistence probe.
 *
 * <p>This repository is used only to prove that Simulator can access
 * PostgreSQL through Spring Data JPA.
 *
 * <p>It works with the technical table {@code simulator_persistence_probe}.
 * It is not a repository for provider fixtures, fault profiles, call journal,
 * DMS metadata, Fee transactions, Core transactions, or Saga business state.
 */
interface SimulatorPersistenceProbeJpaRepository
        extends JpaRepository<SimulatorPersistenceProbeEntity, UUID> {

    long countByName(String name);
}
