package com.digitalbank.lending.saga.platform.persistence.probe;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.foundation.persistence.PersistenceProbe;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and reads the probe table, so tests can check commit, rollback and optimistic locking.
 * It has no business meaning.
 */
@Service
class PersistenceProbeService {

    private final PersistenceProbeJpaRepository repository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    PersistenceProbeService(
            PersistenceProbeJpaRepository repository,
            IdGenerator idGenerator,
            Clock clock
    ) {
        this.repository = repository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @Transactional
    PersistenceProbe create(String name) {
        Instant now = Instant.now(clock);
        PersistenceProbeEntity entity = PersistenceProbeEntity.create(
                idGenerator.newId(),
                name,
                now
        );

        return repository.saveAndFlush(entity).toDomain();
    }

    @Transactional
    PersistenceProbe rename(UUID id, String newName) {
        PersistenceProbeEntity entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Probe record not found"));

        entity.rename(newName, Instant.now(clock));

        return repository.saveAndFlush(entity).toDomain();
    }

    /** Writes one row and then fails, so tests can check the rollback. */
    @Transactional
    void createAndFail(String name) {
        create(name);
        throw new IllegalStateException("Rollback probe failure");
    }

    long countByName(String name) {
        return repository.countByName(name);
    }
}