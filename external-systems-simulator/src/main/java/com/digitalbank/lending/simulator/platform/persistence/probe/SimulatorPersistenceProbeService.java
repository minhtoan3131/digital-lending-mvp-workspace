package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates probe records for persistence foundation tests, including a rollback case.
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
