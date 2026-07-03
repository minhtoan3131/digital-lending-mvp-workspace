package com.digitalbank.lending.saga.platform.persistence.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.foundation.persistence.PersistenceProbe;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Tests the Saga persistence foundation with PostgreSQL.
 *
 * <p>These tests run with the full Saga Spring context and PostgreSQL
 * Testcontainers from {@link AbstractSagaSpringBootIT}.
 *
 * <p>They prove that Flyway-created tables can be used through JPA,
 * Spring transactions roll back failed writes, optimistic locking works
 * through the JPA {@code @Version} field, and test code can replace
 * Clock and IdGenerator with deterministic values.
 *
 * <p>This test uses the technical {@code persistence_probe} table only.
 * It does not test real business schema.
 */
class PersistenceFoundationIT extends AbstractSagaSpringBootIT {

    private static final Instant FIXED_NOW = Instant.parse("2026-06-30T00:00:00Z");

    @Autowired
    private PersistenceProbeService service;

    @Autowired
    private PersistenceProbeJpaRepository repository;

    @Autowired
    private EntityManager entityManager;

    /**
     * Checks that Saga can create a probe row through JPA.
     *
     * <p>The test also proves that the test Clock can provide stable
     * timestamps.
     */
    @Test
    void create_ShouldReturnProbeWithFixedTime_WhenProbeIsSaved() {
        PersistenceProbe probe = service.create("create-probe");

        assertThat(probe.id()).isNotNull();
        assertThat(probe.name()).isEqualTo("create-probe");
        assertThat(probe.version()).isZero();
        assertThat(probe.createdAt()).isEqualTo(FIXED_NOW);
        assertThat(probe.updatedAt()).isEqualTo(FIXED_NOW);
    }

    /**
     * Checks that a failed transaction rolls back the inserted row.
     */
    @Test
    void createAndFail_ShouldRollbackProbe_WhenTransactionFails() {
        assertThatThrownBy(() -> service.createAndFail("rollback-probe"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Rollback probe failure");

        assertThat(service.countByName("rollback-probe")).isZero();
    }

    /**
     * Checks that JPA optimistic locking rejects a stale entity update.
     *
     * <p>The test loads two copies of the same row. The first copy is saved
     * successfully. The second copy still has the old version and must be
     * rejected.
     */
    @Test
    void saveAndFlush_ShouldRejectStaleEntity_WhenOptimisticLockVersionIsOld() {
        PersistenceProbe probe = service.create("lock-probe");

        PersistenceProbeEntity firstCopy = repository.findById(probe.id()).orElseThrow();
        PersistenceProbeEntity secondCopy = repository.findById(probe.id()).orElseThrow();

        entityManager.detach(firstCopy);
        entityManager.detach(secondCopy);

        firstCopy.rename("first-update", FIXED_NOW);
        repository.saveAndFlush(firstCopy);

        secondCopy.rename("second-update", FIXED_NOW);

        assertThatThrownBy(() -> repository.saveAndFlush(secondCopy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    /**
     * Provides deterministic test beans for persistence foundation tests.
     *
     * <p>The fixed Clock makes timestamp assertions stable. The fixed
     * IdGenerator proves that production infrastructure can be replaced in
     * tests.
     */
    @TestConfiguration
    static class TestBeans {

        /**
         * Provides a fixed UTC clock for this test class.
         *
         * @return a fixed test clock
         */
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        /**
         * Provides predictable UUID values for this test class.
         *
         * @return a deterministic ID generator
         */
        @Bean
        @Primary
        IdGenerator fixedIdGenerator() {
            AtomicLong counter = new AtomicLong(1);

            return () -> UUID.fromString(
                    "11111111-1111-4111-8111-" + String.format("%012d", counter.getAndIncrement())
            );
        }
    }
}