package com.digitalbank.lending.simulator.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import org.junit.jupiter.api.Test;

/**
 * Tests Simulator Flyway migration.
 *
 * <p>These tests prove that Flyway runs successfully when the Simulator
 * Spring Boot context starts with PostgreSQL.
 *
 * <p>The migration must create the technical table
 * {@code simulator_persistence_probe} and record a successful entry in
 * {@code flyway_schema_history}.
 *
 * <p>This test only verifies the persistence foundation schema. It does not
 * verify provider fixture, fault profile, call journal, DMS metadata, Fee
 * transaction, Core transaction, or Saga business state tables.
 */
class SimulatorFlywayMigrationTest extends AbstractSimulatorSpringBootIT {

    /**
     * Checks that Flyway creates the Simulator persistence probe table.
     */
    @Test
    void flywayMigration_ShouldCreatePersistenceProbeTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_persistence_probe'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Checks that Flyway records the V1 migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordMigrationHistory_WhenMigrationSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V1__create_simulator_persistence_probe.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }
}