package com.digitalbank.lending.simulator.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

/**
 * Tests the Simulator seed migration.
 *
 * <p>These tests prove that Flyway creates the seed ledger table when the
 * Simulator Spring Boot context starts with PostgreSQL.
 *
 * <p>The migration must create the technical table
 * {@code simulator_seed_record} and record a successful entry in
 * {@code flyway_schema_history}.
 *
 * <p>This test only verifies the seed foundation schema. It does not verify
 * provider fixture tables, fault profile tables, call journal tables, CRM
 * data, Core data, DMS metadata, loan application data, or Saga state.
 */
class SimulatorSeedMigrationIT extends AbstractSimulatorSpringBootIT {

    /**
     * Checks that Flyway creates the Simulator seed record table.
     */
    @Test
    void seedMigration_ShouldCreateSeedRecordTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_seed_record'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Checks that Flyway records the V2 seed migration as successful.
     */
    @Test
    void seedMigration_ShouldRecordMigrationHistory_WhenMigrationSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V2__create_simulator_seed_record.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }
}