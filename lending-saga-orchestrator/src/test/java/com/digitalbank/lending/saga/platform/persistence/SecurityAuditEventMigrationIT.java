package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Verifies the V5-to-V6 upgrade and database protection for audit records.
 *
 * <p>The upgrade test uses a dedicated PostgreSQL schema. Constraint tests
 * write directly through JDBC so Java validation cannot hide a weak database
 * rule.</p>
 */
class SecurityAuditEventMigrationIT extends AbstractSagaSpringBootIT {

    private static final String UPGRADE_SCHEMA = "vs07_audit_upgrade";
    private static final MigrationVersion V5 = MigrationVersion.fromVersion("5");
    private static final UUID EVENT_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID RESOURCE_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID CORRELATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final Instant CREATED_AT =
            Instant.parse("2026-10-13T03:00:00Z");

    @AfterEach
    void removeDedicatedSchema() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + UPGRADE_SCHEMA + " CASCADE");
    }

    /**
     * Proves that V6 upgrades an existing V5 schema without changing old data.
     */
    @Test
    void migration_ShouldUpgradeV5SchemaAndPreserveData_WhenExistingSchemaIsValid() {
        Flyway v5Flyway = flyway(UPGRADE_SCHEMA, V5);
        v5Flyway.clean();
        v5Flyway.migrate();
        JdbcTemplate schemaJdbc = schemaJdbcTemplate(UPGRADE_SCHEMA);

        schemaJdbc.update(
                """
                INSERT INTO persistence_probe (
                    id, version, name, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?)
                """,
                EVENT_ID,
                0L,
                "before-v6",
                Timestamp.from(CREATED_AT),
                Timestamp.from(CREATED_AT));

        flyway(UPGRADE_SCHEMA, MigrationVersion.LATEST).migrate();

        Integer auditTableCount = schemaJdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = ?
                  AND table_name = 'security_audit_event'
                """,
                Integer.class,
                UPGRADE_SCHEMA);
        Integer v6Count = schemaJdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE version = '6'
                  AND success = true
                """,
                Integer.class);
        Integer oldDataCount = schemaJdbc.queryForObject(
                "SELECT COUNT(*) FROM persistence_probe WHERE name = 'before-v6'",
                Integer.class);

        assertThat(auditTableCount).isEqualTo(1);
        assertThat(v6Count).isEqualTo(1);
        assertThat(oldDataCount).isEqualTo(1);
    }

    @ParameterizedTest(name = "database rejects unknown {0}")
    @MethodSource("unknownVocabulary")
    void database_ShouldRejectInsert_WhenVocabularyIsUnknown(
            String field,
            Consumer<AuditRow> mutation) {
        AuditRow row = AuditRow.valid();
        mutation.accept(row);

        assertRejected(row);
    }

    private static Stream<Arguments> unknownVocabulary() {
        return Stream.of(
                arguments("event type", (Consumer<AuditRow>) row ->
                        row.eventType = "UNKNOWN_EVENT"),
                arguments("principal type", (Consumer<AuditRow>) row ->
                        row.principalType = "SERVICE"),
                arguments("action", (Consumer<AuditRow>) row ->
                        row.action = "DELETE_APPLICATION"),
                arguments("resource type", (Consumer<AuditRow>) row ->
                        row.resourceType = "CUSTOMER_PROFILE"),
                arguments("outcome", (Consumer<AuditRow>) row ->
                        row.outcome = "SUCCESS"),
                arguments("reason", (Consumer<AuditRow>) row ->
                        row.reasonCode = "UNKNOWN_REASON"));
    }

    @ParameterizedTest(name = "database rejects missing {0}")
    @MethodSource("missingRequiredValues")
    void database_ShouldRejectInsert_WhenRequiredValueIsNull(
            String field,
            Consumer<AuditRow> mutation) {
        AuditRow row = AuditRow.valid();
        mutation.accept(row);

        assertRejected(row);
    }

    private static Stream<Arguments> missingRequiredValues() {
        return Stream.of(
                arguments("event ID", (Consumer<AuditRow>) row -> row.eventId = null),
                arguments("event type", (Consumer<AuditRow>) row -> row.eventType = null),
                arguments("principal", (Consumer<AuditRow>) row -> row.principalId = null),
                arguments("action", (Consumer<AuditRow>) row -> row.action = null),
                arguments("outcome", (Consumer<AuditRow>) row -> row.outcome = null),
                arguments("reason", (Consumer<AuditRow>) row -> row.reasonCode = null),
                arguments("correlation", (Consumer<AuditRow>) row -> row.correlationId = null),
                arguments("payload", (Consumer<AuditRow>) row -> row.payload = null),
                arguments("created time", (Consumer<AuditRow>) row -> row.createdAt = null));
    }

    @ParameterizedTest
    @MethodSource("invalidPrincipalIds")
    void database_ShouldRejectInsert_WhenPrincipalIdIsInvalid(String principalId) {
        AuditRow row = AuditRow.valid();
        row.principalId = principalId;

        assertRejected(row);
    }

    private static Stream<String> invalidPrincipalIds() {
        return Stream.of("", " ", " customer-user-001", "a".repeat(129));
    }

    @ParameterizedTest
    @MethodSource("invalidResourcePairs")
    void database_ShouldRejectInsert_WhenResourcePairIsIncomplete(
            String resourceType,
            UUID resourceId) {
        AuditRow row = AuditRow.valid();
        row.resourceType = resourceType;
        row.resourceId = resourceId;

        assertRejected(row);
    }

    private static Stream<Arguments> invalidResourcePairs() {
        return Stream.of(
                arguments("LOAN_APPLICATION", null),
                arguments(null, RESOURCE_ID));
    }

    @ParameterizedTest
    @MethodSource("invalidPayloads")
    void database_ShouldRejectInsert_WhenPayloadIsNotJsonObject(String payload) {
        AuditRow row = AuditRow.valid();
        row.payload = payload;

        assertRejected(row);
    }

    private static Stream<Arguments> invalidPayloads() {
        return Stream.of(
                arguments((String) null),
                arguments("[]"),
                arguments("\"text\""),
                arguments("42"),
                arguments("null"));
    }

    @Test
    void database_ShouldRejectInsert_WhenEvidenceReferenceIsBlank() {
        AuditRow row = AuditRow.valid();
        row.evidenceReference = " ";

        assertRejected(row);
    }

    /**
     * Proves that the database accepts the amount event used by the confirm flow.
     */
    @Test
    void database_ShouldAcceptInsert_WhenFutureAmountEventIsValid() {
        AuditRow row = AuditRow.valid();
        row.eventType = "APPROVED_AMOUNT_TAMPERING";
        row.action = "CONFIRM_DISBURSEMENT";
        row.reasonCode = "APPROVED_AMOUNT_MISMATCH";

        insert(row);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM security_audit_event",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }

    private void assertRejected(AuditRow row) {
        assertThatThrownBy(() -> insert(row))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * Inserts one row directly so database constraints are tested independently
     * from the Java model and JPA mapping.
     */
    private void insert(AuditRow row) {
        jdbcTemplate.update(
                """
                INSERT INTO security_audit_event (
                    security_audit_event_id,
                    event_type,
                    principal_type,
                    principal_id,
                    action,
                    resource_type,
                    resource_id,
                    outcome,
                    reason_code,
                    correlation_id,
                    evidence_reference,
                    payload,
                    created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
                """,
                row.eventId,
                row.eventType,
                row.principalType,
                row.principalId,
                row.action,
                row.resourceType,
                row.resourceId,
                row.outcome,
                row.reasonCode,
                row.correlationId,
                row.evidenceReference,
                row.payload,
                timestamp(row.createdAt));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Flyway flyway(String schema, MigrationVersion target) {
        FluentConfiguration configuration = Flyway.configure()
                .dataSource(
                        postgres.getJdbcUrl(),
                        postgres.getUsername(),
                        postgres.getPassword())
                .locations("classpath:db/migration")
                .schemas(schema)
                .defaultSchema(schema)
                .createSchemas(true)
                .cleanDisabled(false)
                .target(target);
        return configuration.load();
    }

    private static JdbcTemplate schemaJdbcTemplate(String schema) {
        String separator = postgres.getJdbcUrl().contains("?") ? "&" : "?";
        String schemaUrl = postgres.getJdbcUrl()
                + separator
                + "currentSchema="
                + schema;
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                schemaUrl,
                postgres.getUsername(),
                postgres.getPassword());
        return new JdbcTemplate(dataSource);
    }

    /**
     * Mutable test fixture used to change one database input at a time.
     */
    private static final class AuditRow {

        private UUID eventId = EVENT_ID;
        private String eventType = "RESOURCE_OWNERSHIP_VIOLATION";
        private String principalType = "CUSTOMER";
        private String principalId = "customer-user-001";
        private String action = "READ_APPLICATION";
        private String resourceType = "LOAN_APPLICATION";
        private UUID resourceId = RESOURCE_ID;
        private String outcome = "REJECTED";
        private String reasonCode = "OWNERSHIP_MISMATCH";
        private UUID correlationId = CORRELATION_ID;
        private String evidenceReference;
        private String payload = "{}";
        private Instant createdAt = CREATED_AT;

        private static AuditRow valid() {
            return new AuditRow();
        }
    }
}
