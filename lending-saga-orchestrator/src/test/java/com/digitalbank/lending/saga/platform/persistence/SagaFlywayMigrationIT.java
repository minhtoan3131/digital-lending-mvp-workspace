package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import org.junit.jupiter.api.Test;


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

    /**
     * Checks that Flyway creates the loan application and idempotency tables.
     */
    @Test
    void flywayMigration_ShouldCreateSubmitApplicationTables_WhenApplicationStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN (
                      'loan_application',
                      'loan_document_reference',
                      'idempotency_record'
                  )
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(3);
    }

    /**
     * Checks that Flyway records the submit application migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordSubmitApplicationMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V2__create_submit_application_state.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }


    /**
     * Checks that Flyway creates the durable underwriting intent table.
     */
    @Test
    void flywayMigration_ShouldCreateUnderwritingExecution_WhenApplicationStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'underwriting_execution'
                """,
                Integer.class);

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Checks that Flyway records the append-only audit migration.
     */
    @Test
    void flywayMigration_ShouldRecordUnderwritingMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V3__create_underwriting_execution.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway applies the underwriting invariant hardening.
     */
    @Test
    void flywayMigration_ShouldRecordUnderwritingHardening_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V4__harden_underwriting_execution_invariants.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }


    /**
     * Verifies that a clean database applies the contract signing hardening migration.
     */
    @Test
    void flywayMigration_ShouldRecordContractSigningHardening_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V5__harden_contract_signing_invariants.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that a clean database creates the security audit event table.
     */
    @Test
    void flywayMigration_ShouldCreateSecurityAuditEventTable_WhenApplicationStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'security_audit_event'
                """,
                Integer.class);

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway records the V6 audit migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordSecurityAuditMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V6__create_security_audit_event.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway creates the disbursement transaction table.
     */
    @Test
    void flywayMigration_ShouldCreateDisbursementTransactionTable_WhenApplicationStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'disbursement_transaction'
                """,
                Integer.class);

        assertThat(tableCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway records the V7 migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordDisbursementTransactionMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V7__create_disbursement_transaction.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway records the V8 migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordDisbursementClaimMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V8__add_disbursement_claim_and_fee_result.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway records the V9 migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordDisbursementCoreTraceMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V9__add_disbursement_core_trace_and_reference.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    /**
     * Verifies that Flyway records the V10 migration as successful.
     */
    @Test
    void flywayMigration_ShouldRecordDisbursementNextAttemptMigration_WhenItSucceeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V10__add_disbursement_next_attempt.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }


}