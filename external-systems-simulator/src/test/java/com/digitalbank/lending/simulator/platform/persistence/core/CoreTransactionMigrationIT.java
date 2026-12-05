package com.digitalbank.lending.simulator.platform.persistence.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Protects the core transaction table: the migration runs, and each constraint rejects a bad row.
 */
class CoreTransactionMigrationIT extends AbstractSimulatorSpringBootIT {

    @Test
    void migration_ShouldCreateCoreTransactionTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_core_transaction'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    @Test
    void migration_ShouldBeRecordedByFlyway_WhenV7Succeeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V7__create_simulator_core_transaction.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }

    @Test
    void migration_ShouldBeRecordedByFlyway_WhenV8Succeeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V8__allow_simulator_core_rejection.sql'
                  AND success = true
                """,
                Integer.class);

        assertThat(migrationCount).isEqualTo(1);
    }

    @Test
    void database_ShouldAcceptMultipleRejectedTransfersWithoutHostIds() {
        insertOutcome("REJECTED", null, false, "ACCOUNT_CLOSED", true);
        insertOutcome("REJECTED", null, false, "ACCOUNT_CLOSED", true);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction "
                        + "WHERE transaction_status = 'REJECTED'",
                Integer.class);
        assertThat(count).isEqualTo(2);
    }

    /** A partially populated outcome must fail even when a checked column is NULL. */
    @ParameterizedTest(name = "database rejects {0}")
    @MethodSource("invalidOutcomes")
    void database_ShouldRejectIncompleteOrMixedOutcomes(
            String description, String status, String hostId, boolean hasBookedAt,
            String rejectionCode, boolean hasRejectedAt) {
        assertThatThrownBy(() -> insertOutcome(
                status, hostId, hasBookedAt, rejectionCode, hasRejectedAt))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_simulator_core_transaction_outcome");
    }

    private static Stream<Arguments> invalidOutcomes() {
        return Stream.of(
                arguments("booking without host ID", "BOOKED", null, true, null, false),
                arguments("booking without time", "BOOKED", "CORE-1", false, null, false),
                arguments("booking with rejection code", "BOOKED", "CORE-1", true,
                        "ACCOUNT_CLOSED", false),
                arguments("booking with rejection time", "BOOKED", "CORE-1", true, null, true),
                arguments("rejection with host ID", "REJECTED", "CORE-1", false,
                        "ACCOUNT_CLOSED", true),
                arguments("rejection with booking time", "REJECTED", null, true,
                        "ACCOUNT_CLOSED", true),
                arguments("rejection without code", "REJECTED", null, false, null, true),
                arguments("rejection with blank code", "REJECTED", null, false, " \t", true),
                arguments("rejection without time", "REJECTED", null, false,
                        "ACCOUNT_CLOSED", false));
    }

    private void insertOutcome(
            String status, String hostId, boolean hasBookedAt, String code, boolean hasRejectedAt) {
        jdbcTemplate.update(
                """
                INSERT INTO simulator_core_transaction
                    (client_transaction_ref, host_transaction_id, transaction_status,
                     transaction_amount, currency_code, booked_at, rejection_code, rejected_at)
                VALUES (?, ?, ?, 1, '704', CASE WHEN ? THEN CURRENT_TIMESTAMP END,
                        ?, CASE WHEN ? THEN CURRENT_TIMESTAMP END)
                """,
                UUID.randomUUID(), hostId, status, hasBookedAt, code, hasRejectedAt);
    }

    @Test
    void database_ShouldAcceptInsert_WhenRowIsValid() {
        insert(UUID.randomUUID(), "CORE-1", "BOOKED", 50_000_000, "704");
        insert(UUID.randomUUID(), "CORE-2", "BOOKED", 1, "704");

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);

        assertThat(rowCount).isEqualTo(2);
    }

    @ParameterizedTest(name = "database rejects {0}")
    @MethodSource("invalidRows")
    void database_ShouldRejectInsert_WhenRowBreaksAConstraint(
            String description,
            String hostTransactionId,
            String status,
            long amount,
            String currencyCode) {
        assertThatThrownBy(() -> insert(
                UUID.randomUUID(), hostTransactionId, status, amount, currencyCode))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectInsert_WhenClientTransactionRefAlreadyExists() {
        UUID clientTransactionRef = UUID.randomUUID();
        insert(clientTransactionRef, "CORE-1", "BOOKED", 50_000_000, "704");

        assertThatThrownBy(() -> insert(clientTransactionRef, "CORE-2", "BOOKED", 50_000_000, "704"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectInsert_WhenHostTransactionIdAlreadyExists() {
        insert(UUID.randomUUID(), "CORE-1", "BOOKED", 50_000_000, "704");

        assertThatThrownBy(() -> insert(UUID.randomUUID(), "CORE-1", "BOOKED", 50_000_000, "704"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Stream<Arguments> invalidRows() {
        return Stream.of(
                arguments("missing host transaction ID", null, "BOOKED", 50_000_000L, "704"),
                arguments("unknown status", "CORE-1", "PENDING", 50_000_000L, "704"),
                arguments("zero amount", "CORE-1", "BOOKED", 0L, "704"),
                arguments("negative amount", "CORE-1", "BOOKED", -1L, "704"),
                arguments("other currency code", "CORE-1", "BOOKED", 50_000_000L, "840"));
    }

    private void insert(
            UUID clientTransactionRef,
            String hostTransactionId,
            String status,
            long amount,
            String currencyCode) {
        jdbcTemplate.update(
                """
                INSERT INTO simulator_core_transaction
                    (client_transaction_ref, host_transaction_id, transaction_status,
                     transaction_amount, currency_code, booked_at)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """,
                clientTransactionRef,
                hostTransactionId,
                status,
                amount,
                currencyCode
        );
    }
}
