package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Integration tests verifying schema upgrades from V4 to V5 with populated data.
 *
 * <p>Executes migration scenarios inside dedicated PostgreSQL schemas to prevent
 * destructive operations from interfering with the shared Spring application context.</p>
 */
class ContractSigningMigrationIT extends AbstractSagaSpringBootIT {

    private static final String VALID_SCHEMA = "vs06_valid_contract_upgrade";
    private static final String INVALID_SCHEMA = "vs06_invalid_contract_upgrade";
    private static final MigrationVersion V4 = MigrationVersion.fromVersion("4");
    private static final Instant NOW = Instant.parse("2026-08-21T03:00:00Z");

    /**
     * Cleans up dedicated test schemas after each execution to avoid schema leakage.
     */
    @AfterEach
    void removeDedicatedSchemas() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + VALID_SCHEMA + " CASCADE");
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + INVALID_SCHEMA + " CASCADE");
    }

    /**
     * Verifies that a V4 schema with valid legacy data upgrades to V5 successfully.
     *
     * <p>Proves that both unsigned records and signed records adhering to numeric-dot-numeric
     * format are preserved without constraint violations during V5 migration.</p>
     */
    @Test
    void migration_ShouldUpgradePopulatedV4Schema_WhenContractDataIsValid() {
        prepareV4Schema(VALID_SCHEMA);
        JdbcTemplate schemaJdbc = schemaJdbcTemplate(VALID_SCHEMA);
        insertApplication(
                schemaJdbc,
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                false,
                null,
                null
        );
        insertApplication(
                schemaJdbc,
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                true,
                "1.0",
                NOW.plusSeconds(1)
        );

        flyway(VALID_SCHEMA, MigrationVersion.LATEST).migrate();

        Integer migrationCount = schemaJdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE version = '5'
                  AND success = true
                """,
                Integer.class
        );
        Integer applicationCount = schemaJdbc.queryForObject(
                "SELECT COUNT(*) FROM loan_application",
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
        assertThat(applicationCount).isEqualTo(2);
    }

    /**
     * Verifies that V5 migration fails fast before modifying constraints if invalid legacy data exists.
     *
     * <p>Proves that records valid under V2 (e.g., 'v1.0') but invalid under V5 trigger
     * the pre-check exception, leaving the schema history clean without recording a successful V5.</p>
     */
    @Test
    void migration_ShouldFailBeforeReplacingConstraint_WhenLegacyVersionIsInvalid() {
        prepareV4Schema(INVALID_SCHEMA);
        JdbcTemplate schemaJdbc = schemaJdbcTemplate(INVALID_SCHEMA);
        insertApplication(
                schemaJdbc,
                UUID.fromString("33333333-3333-4333-8333-333333333333"),
                true,
                "v1.0",
                NOW.plusSeconds(1)
        );

        assertThatThrownBy(() -> flyway(
                INVALID_SCHEMA,
                MigrationVersion.LATEST).migrate())
                .isInstanceOf(FlywayException.class)
                .hasStackTraceContaining(
                        "Existing loan application contract data is invalid"
                );

        Integer successfulV5Count = schemaJdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE version = '5'
                  AND success = true
                """,
                Integer.class
        );
        assertThat(successfulV5Count).isZero();
    }

    /**
     * Prepares a clean schema initialized strictly up to migration version V4.
     *
     * @param schema the target PostgreSQL schema name
     */
    private void prepareV4Schema(String schema) {
        Flyway flyway = flyway(schema, V4);
        flyway.clean();
        flyway.migrate();
    }

    /**
     * Constructs a programmatic Flyway instance configured for a specific schema and target version.
     *
     * @param schema the target PostgreSQL schema name
     * @param target the target migration version boundary
     * @return the configured Flyway instance
     */
    private static Flyway flyway(String schema, MigrationVersion target) {
        FluentConfiguration configuration = Flyway.configure()
                .dataSource(
                        postgres.getJdbcUrl(),
                        postgres.getUsername(),
                        postgres.getPassword()
                )
                .locations("classpath:db/migration")
                .schemas(schema)
                .defaultSchema(schema)
                .createSchemas(true)
                .cleanDisabled(false)
                .target(target);
        return configuration.load();
    }

    /**
     * Creates a JdbcTemplate scoped to a specific PostgreSQL schema via search_path configuration.
     *
     * @param schema the target PostgreSQL schema name
     * @return a scoped JdbcTemplate instance
     */
    private static JdbcTemplate schemaJdbcTemplate(String schema) {
        String separator = postgres.getJdbcUrl().contains("?") ? "&" : "?";
        String schemaUrl = postgres.getJdbcUrl()
                + separator
                + "currentSchema="
                + schema;
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                schemaUrl,
                postgres.getUsername(),
                postgres.getPassword()
        );
        return new JdbcTemplate(dataSource);
    }

    /**
     * Directly inserts a legacy loan application record to simulate pre-existing database state.
     *
     * @param schemaJdbc the schema-scoped JdbcTemplate
     * @param applicationId the application identifier
     * @param contractSigned whether the contract is signed
     * @param contractVersion the contract version label
     * @param contractSignedAt the timestamp when the contract was signed
     */
    private static void insertApplication(
            JdbcTemplate schemaJdbc,
            UUID applicationId,
            boolean contractSigned,
            String contractVersion,
            Instant contractSignedAt) {
        Timestamp signedTimestamp = contractSignedAt == null
                ? null
                : Timestamp.from(contractSignedAt);
        Timestamp updatedTimestamp = contractSignedAt == null
                ? Timestamp.from(NOW)
                : signedTimestamp;

        schemaJdbc.update(
                """
                INSERT INTO loan_application (
                    id,
                    version,
                    customer_subject,
                    cif_code,
                    product_code,
                    requested_amount,
                    approved_amount,
                    currency,
                    term_months,
                    loan_purpose,
                    settlement_account_id,
                    application_status,
                    contract_signed,
                    contract_version,
                    contract_signed_at,
                    submitted_at,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                applicationId,
                0L,
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                50_000_000L,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                "APPROVED",
                contractSigned,
                contractVersion,
                signedTimestamp,
                Timestamp.from(NOW),
                Timestamp.from(NOW),
                updatedTimestamp
        );
    }
}