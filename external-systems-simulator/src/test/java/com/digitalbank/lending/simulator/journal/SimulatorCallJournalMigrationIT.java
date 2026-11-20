package com.digitalbank.lending.simulator.journal;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import org.junit.jupiter.api.Test;

/**
 * Integration tests for the Simulator call journal Flyway migration.
 *
 * <p>These tests check that the call journal table exists after the context starts.
 */
class SimulatorCallJournalMigrationIT extends AbstractSimulatorSpringBootIT {

    /**
     * Verifies that the call journal table is created by Flyway.
     */
    @Test
    void simulatorCallJournalMigration_ShouldCreateSimulatorCallJournalTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_call_journal'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Verifies that the call journal migration is recorded as successful.
     */
    @Test
    void simulatorCallJournalMigration_ShouldRecordFlywayMigrationHistory_WhenV4MigrationSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V4__create_simulator_call_journal.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }
}