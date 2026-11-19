package com.digitalbank.lending.simulator.platform.persistence.fee;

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
 * Protects the fee operation table: the migration runs, and each constraint rejects a bad row.
 */
class FeeOperationMigrationIT extends AbstractSimulatorSpringBootIT {

    @Test
    void migration_ShouldCreateFeeOperationTable_WhenApplicationContextStarts() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_fee_operation'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    @Test
    void migration_ShouldBeRecordedByFlyway_WhenV6Succeeds() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V6__create_simulator_fee_operation.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }

    @Test
    void database_ShouldAcceptInsert_WhenRowIsValid() {
        insert("COLLECTED", "FEE-TXN-1", 100_000, "VND");
        insert("DECLINED", null, 100_000, "VND");

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_operation", Integer.class);

        assertThat(rowCount).isEqualTo(2);
    }

    @ParameterizedTest(name = "database rejects {0}")
    @MethodSource("invalidRows")
    void database_ShouldRejectInsert_WhenRowBreaksAConstraint(
            String description,
            String outcome,
            String transactionReference,
            long feeAmount,
            String currency) {
        assertThatThrownBy(() -> insert(outcome, transactionReference, feeAmount, currency))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void database_ShouldRejectInsert_WhenFeeOperationIdAlreadyExists() {
        UUID feeOperationId = UUID.randomUUID();
        insert(feeOperationId, "COLLECTED", "FEE-TXN-1", 100_000, "VND");

        assertThatThrownBy(() -> insert(feeOperationId, "DECLINED", null, 100_000, "VND"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Stream<Arguments> invalidRows() {
        return Stream.of(
                arguments("unknown outcome", "PENDING", null, 100_000L, "VND"),
                arguments("collected without reference", "COLLECTED", null, 100_000L, "VND"),
                arguments("collected with blank reference", "COLLECTED", "  ", 100_000L, "VND"),
                arguments("declined with reference", "DECLINED", "FEE-TXN-1", 100_000L, "VND"),
                arguments("zero fee amount", "COLLECTED", "FEE-TXN-1", 0L, "VND"),
                arguments("other currency", "COLLECTED", "FEE-TXN-1", 100_000L, "USD"));
    }

    private void insert(String outcome, String transactionReference, long feeAmount, String currency) {
        insert(UUID.randomUUID(), outcome, transactionReference, feeAmount, currency);
    }

    private void insert(
            UUID feeOperationId,
            String outcome,
            String transactionReference,
            long feeAmount,
            String currency) {
        jdbcTemplate.update(
                """
                INSERT INTO simulator_fee_operation
                    (fee_operation_id, application_reference, outcome, transaction_reference,
                     fee_amount, currency, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """,
                feeOperationId,
                UUID.randomUUID(),
                outcome,
                transactionReference,
                feeAmount,
                currency
        );
    }
}
