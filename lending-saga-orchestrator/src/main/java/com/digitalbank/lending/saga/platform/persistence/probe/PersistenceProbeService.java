package com.digitalbank.lending.saga.platform.persistence.probe;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.foundation.persistence.PersistenceProbe;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service used to verify the Saga persistence foundation.
 *
 * <p>This service writes and reads the technical {@code persistence_probe}
 * table. It proves that Saga can use Spring transactions, Spring Data JPA,
 * Flyway-created tables, Clock, and IdGenerator with PostgreSQL.
 *
 * <p>This is not a business service. It must not be used for loan
 * applications, disbursements, idempotency, outbox, DLQ, or audit logic.
 *
 * <p>The methods use explicit transaction boundaries so tests can prove
 * commit, rollback, and optimistic locking behavior.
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

    /**
     * Creates one probe row in one transaction.
     *
     * <p>The ID is created by {@link IdGenerator}. The timestamps are created
     * from the shared Saga {@link Clock}.
     *
     * @param name the probe name
     * @return the saved probe domain object
     */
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

    /**
     * Renames one probe row in one transaction.
     *
     * <p>This method is used by tests to prove update mapping and optimistic
     * locking through the JPA {@code @Version} field.
     *
     * @param id the probe ID
     * @param newName the new probe name
     * @return the updated probe domain object
     */
    @Transactional
    PersistenceProbe rename(UUID id, String newName) {
        PersistenceProbeEntity entity = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Probe record not found"));

        entity.rename(newName, Instant.now(clock));

        return repository.saveAndFlush(entity).toDomain();
    }

    /**
     * Creates one probe row and then fails in the same transaction.
     *
     * <p>Tests use this method to prove that database changes are rolled back
     * when the transaction fails.
     *
     * @param name the probe name
     */
    @Transactional
    void createAndFail(String name) {
        create(name);
        throw new IllegalStateException("Rollback probe failure");
    }

    /**
     * Counts probe rows with the given name.
     *
     * <p>Tests use this method to verify committed and rolled back changes.
     *
     * @param name the probe name
     * @return the number of probe rows with the given name
     */
    long countByName(String name) {
        return repository.countByName(name);
    }
}