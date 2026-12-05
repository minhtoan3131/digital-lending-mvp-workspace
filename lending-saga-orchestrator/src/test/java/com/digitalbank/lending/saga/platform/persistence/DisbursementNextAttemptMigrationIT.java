package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Verifies the upgrade of a database that already has disbursement transactions. It uses its own
 * schema, so it does not change the shared test data.
 */
class DisbursementNextAttemptMigrationIT extends AbstractSagaSpringBootIT {

    private static final String SCHEMA = "disbursement_next_attempt_upgrade";
    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant UPDATED_AT = CREATED_AT.plusSeconds(60);

    @AfterEach
    void removeDedicatedSchema() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Test
    void migration_ShouldSetPastNextAttempt_WhenUnknownTransactionAlreadyExists() {
        flyway("9").clean();
        flyway("9").migrate();
        JdbcTemplate schemaJdbc = schemaJdbcTemplate();
        UUID unknownId = insertTransaction(
                schemaJdbc, "CORE_TIMEOUT_UNKNOWN", "FEE-TX-1", UUID.randomUUID());
        UUID newId = insertTransaction(schemaJdbc, "INIT", null, null);

        flyway("10").migrate();

        assertThat(nextAttemptAt(schemaJdbc, unknownId)).isEqualTo(Timestamp.from(UPDATED_AT));
        assertThat(nextAttemptAt(schemaJdbc, newId)).isNull();
    }

    @Test
    void migration_ShouldPreserveExistingTickets_WhenRefundFieldsAreAdded() {
        flyway("10").migrate();
        JdbcTemplate schemaJdbc = schemaJdbcTemplate();
        UUID trace = UUID.randomUUID();
        UUID unknownId = insertTransaction(
                schemaJdbc, "CORE_DISBURSING", "FEE-TX-1", trace);
        schemaJdbc.update("""
                UPDATE disbursement_transaction
                SET execution_status = 'CORE_TIMEOUT_UNKNOWN', next_attempt_at = ?
                WHERE id = ?
                """, Timestamp.from(UPDATED_AT), unknownId);
        UUID failedId = insertTransaction(schemaJdbc, "INIT", null, null);
        schemaJdbc.update("""
                UPDATE disbursement_transaction
                SET execution_status = 'FAILED',
                    failure_reason = 'FEE_COLLECTION_DEFINITIVE_FAILURE'
                WHERE id = ?
                """, failedId);
        UUID completedId =
                insertTransaction(schemaJdbc, "CORE_DISBURSING", "FEE-TX-2", UUID.randomUUID());
        schemaJdbc.update("""
                UPDATE disbursement_transaction
                SET execution_status = 'COMPLETED', core_reference_no = 'CORE-1'
                WHERE id = ?
                """, completedId);
        var unknownBefore = existingFields(schemaJdbc, unknownId);
        var failedBefore = existingFields(schemaJdbc, failedId);
        var completedBefore = existingFields(schemaJdbc, completedId);

        flyway("11").migrate();

        assertThat(existingFields(schemaJdbc, unknownId)).isEqualTo(unknownBefore);
        assertThat(existingFields(schemaJdbc, failedId)).isEqualTo(failedBefore);
        assertThat(existingFields(schemaJdbc, completedId)).isEqualTo(completedBefore);
        assertThat(schemaJdbc.queryForObject("""
                SELECT COUNT(*) FROM disbursement_transaction
                WHERE core_rejection_code IS NULL AND refund_operation_id IS NULL
                    AND fee_refund_ref IS NULL
                """, Integer.class)).isEqualTo(3);
    }

    private static Map<String, Object> existingFields(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForMap("""
                SELECT execution_status, fee_transaction_ref, core_trace_no, core_reference_no,
                    failure_reason, next_attempt_at, version
                FROM disbursement_transaction WHERE id = ?
                """, id);
    }

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .schemas(SCHEMA)
                .defaultSchema(SCHEMA)
                .createSchemas(true)
                .cleanDisabled(false)
                .target(target)
                .load();
    }

    private static JdbcTemplate schemaJdbcTemplate() {
        String separator = postgres.getJdbcUrl().contains("?") ? "&" : "?";
        String schemaUrl = postgres.getJdbcUrl() + separator + "currentSchema=" + SCHEMA;
        return new JdbcTemplate(new DriverManagerDataSource(
                schemaUrl, postgres.getUsername(), postgres.getPassword()));
    }

    private static UUID insertTransaction(
            JdbcTemplate schemaJdbc,
            String status,
            String feeTransactionRef,
            UUID coreTraceNo) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(schemaJdbc, applicationId);
        UUID transactionId = UUID.randomUUID();
        schemaJdbc.update(
                """
                INSERT INTO disbursement_transaction (
                    id, version, loan_application_id, execution_status,
                    fee_operation_id, correlation_id, created_at, updated_at,
                    fee_transaction_ref, core_trace_no
                )
                VALUES (?, 0, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                transactionId,
                applicationId,
                status,
                UUID.randomUUID(),
                UUID.randomUUID(),
                Timestamp.from(CREATED_AT),
                Timestamp.from(UPDATED_AT),
                feeTransactionRef,
                coreTraceNo);
        return transactionId;
    }

    private static Timestamp nextAttemptAt(JdbcTemplate schemaJdbc, UUID transactionId) {
        return schemaJdbc.queryForObject(
                "SELECT next_attempt_at FROM disbursement_transaction WHERE id = ?",
                Timestamp.class,
                transactionId);
    }
}
