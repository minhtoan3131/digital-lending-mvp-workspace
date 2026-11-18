package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SimulatorPersistenceProbeJpaRepository
        extends JpaRepository<SimulatorPersistenceProbeEntity, UUID> {

    long countByName(String name);
}
