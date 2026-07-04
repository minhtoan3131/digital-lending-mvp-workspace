package com.digitalbank.lending.simulator.platform.persistence.probe;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.testsupport.SimulatorFixedClockTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
@Import(SimulatorFixedClockTestConfiguration.class)
class SimulatorPersistenceFoundationIT extends AbstractSimulatorSpringBootIT {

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
        assertThat(probe.createdAt()).isEqualTo(SimulatorFixedClockTestConfiguration.FIXED_NOW);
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
}