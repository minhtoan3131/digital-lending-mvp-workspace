package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import org.junit.jupiter.api.Test;

/**
 * Tests Saga Flyway migration for the persistence foundation.
 *
 * <p>These tests prove that Flyway runs when the Saga test context starts
 * and creates the technical {@code persistence_probe} table.
 *
 * <p>The tests also check that the migration is recorded successfully in
 * Flyway schema history.
 *
 * <p>This test does not verify real business schema.
 */
class SagaFlywayMigrationIT extends AbstractSagaSpringBootIT {

    /**
     * Checks that Flyway creates the technical persistence probe table.
     */
    @Test
    void flywayMigration_ShouldCreatePersistenceProbeTable_WhenApplicationStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'persistence_probe'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Checks that Flyway records the migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordMigrationHistory_WhenMigrationSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V1__create_persistence_probe.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }
}