package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service used to prove Simulator persistence and transaction behavior.
 *
 * <p>This service creates records in the technical table
 * {@code simulator_persistence_probe}. It is used only by persistence
 * foundation tests.
 *
 * <p>The service proves that Simulator can create records through JPA, use
 * the shared {@link Clock}, flush data to PostgreSQL, read data through a
 * repository query, and roll back a transaction when an error happens.
 *
 * <p>This is not a provider service, seed service, fault profile service,
 * call journal service, DMS service, Fee service, or Core Banking service.
 */
@Service
class SimulatorPersistenceProbeService {

    private final SimulatorPersistenceProbeJpaRepository repository;
    private final Clock clock;

    SimulatorPersistenceProbeService(
            SimulatorPersistenceProbeJpaRepository repository,
            Clock clock
    ) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    SimulatorPersistenceProbe create(String name) {
        SimulatorPersistenceProbeEntity entity = SimulatorPersistenceProbeEntity.create(
                UUID.randomUUID(),
                name,
                Instant.now(clock)
        );

        return repository.saveAndFlush(entity).toResult();
    }

    @Transactional
    void createAndFail(String name) {
        create(name);
        throw new IllegalStateException("Rollback probe failure");
    }

    long countByName(String name) {
        return repository.countByName(name);
    }
}
