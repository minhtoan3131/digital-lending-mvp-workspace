package com.digitalbank.lending.simulator.platform.persistence.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Tests the Simulator persistence foundation.
 *
 * <p>These tests prove that Simulator can use PostgreSQL, Flyway, JPA,
 * Spring transactions, and the shared {@link Clock} in the Spring Boot test
 * context.
 *
 * <p>The tests use the technical table {@code simulator_persistence_probe}.
 * This table is only a persistence probe. It is not a provider fixture,
 * fault profile, call journal, DMS metadata, Fee transaction, Core
 * transaction, or Saga business state.
 */
class SimulatorPersistenceFoundationTest extends AbstractSimulatorSpringBootIT {

    private static final Instant FIXED_NOW = Instant.parse("2026-07-01T00:00:00Z");

    @Autowired
    private SimulatorPersistenceProbeService service;

    /**
     * Checks that Simulator can create a probe record through JPA.
     *
     * <p>The fixed clock proves that the service uses the shared
     * {@link Clock} bean instead of direct system time.
     */
    @Test
    void probeService_ShouldCreateProbeRecord_WhenNameIsValid() {
        SimulatorPersistenceProbe probe = service.create("create-probe");

        assertThat(probe.id()).isNotNull();
        assertThat(probe.name()).isEqualTo("create-probe");
        assertThat(probe.createdAt()).isEqualTo(FIXED_NOW);
    }

    /**
     * Checks that a runtime exception rolls back the probe insert.
     *
     * <p>After the transaction fails, no committed probe record with the same
     * name must exist in PostgreSQL.
     */
    @Test
    void transaction_ShouldRollbackProbeInsert_WhenRuntimeExceptionIsThrown() {
        assertThatThrownBy(() -> service.createAndFail("rollback-probe"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Rollback probe failure");

        assertThat(service.countByName("rollback-probe")).isZero();
    }

    /**
     * Test bean overrides used by this integration test.
     *
     * <p>The fixed clock makes persistence timestamps stable and easy to
     * assert.
     */
    @TestConfiguration
    static class TestBeans {

        /**
         * Provides a fixed clock for persistence foundation tests.
         *
         * @return the fixed test clock
         */
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }
    }
}