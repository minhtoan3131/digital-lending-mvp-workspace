package com.digitalbank.lending.simulator.fault;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import org.junit.jupiter.api.Test;

/**
 * Tests the Simulator fault profile migration.
 *
 * <p>These tests verify that Flyway creates the fault profile foundation schema
 * when the Simulator Spring Boot context starts with PostgreSQL.
 *
 * <p>The migration must create the technical table
 * {@code simulator_fault_profile}, record a successful entry in
 * {@code flyway_schema_history}, and insert the default active profile row.
 *
 * <p>These tests only verify the persistence foundation for fault profile
 * state. They do not verify provider behavior, fault decision logic, fault
 * sequence handling, call journal behavior, or actual provider error
 * responses.
 */
class SimulatorFaultProfileMigrationIT extends AbstractSimulatorSpringBootIT {

    /**
     * Checks that Flyway creates the Simulator fault profile table.
     */
    @Test
    void faultProfileMigration_ShouldCreateFaultProfileTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_fault_profile'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Checks that Flyway records the V3 fault profile migration as successful.
     */
    @Test
    void faultProfileMigration_ShouldRecordMigrationHistory_WhenMigrationSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V3__create_simulator_fault_profile.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Checks that the migration inserts the default active profile.
     */
    @Test
    void faultProfileMigration_ShouldCreateDefaultActiveProfile_WhenMigrationRuns() {
        String activeProfile = jdbcTemplate.queryForObject(
                """
                SELECT active_profile
                FROM simulator_fault_profile
                WHERE profile_key = 'ACTIVE'
                """,
                String.class
        );

        assertThat(activeProfile).isEqualTo("NONE");
    }
}