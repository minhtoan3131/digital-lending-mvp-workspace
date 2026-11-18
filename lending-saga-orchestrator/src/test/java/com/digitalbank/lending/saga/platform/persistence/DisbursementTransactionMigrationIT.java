package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Verifies the disbursement transaction table rules in PostgreSQL.
 *
 * <p>Rows are written with SQL, so a weak database rule cannot hide behind
 * Java validation.
 */
class DisbursementTransactionMigrationIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Test
    void migration_ShouldCreateExpectedColumns_WhenApplicationStarts() {
        List<String> columns = jdbcTemplate.queryForList(
                """
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = 'disbursement_transaction'
                """,
                String.class);

        assertThat(columns).containsExactlyInAnyOrder(
                "id",
                "version",
                "loan_application_id",
                "execution_status",
                "fee_operation_id",
                "correlation_id",
                "created_at",
                "updated_at");
    }

    @ParameterizedTest
    @EnumSource(DisbursementExecutionStatus.class)
    void insert_ShouldAcceptStatus_WhenStatusIsInJavaEnum(DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        insertTransaction(applicationId, UUID.randomUUID(), status.name());

        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM disbursement_transaction WHERE execution_status = ?",
                Integer.class,
                status.name());
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void insert_ShouldRejectRow_WhenStatusIsUnknown() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertTransaction(applicationId, UUID.randomUUID(), "UNKNOWN"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_status");
    }

    @Test
    void insert_ShouldRejectRow_WhenFeeOperationIdIsNull() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO disbursement_transaction (
                    id, version, loan_application_id, execution_status,
                    fee_operation_id, correlation_id, created_at, updated_at
                )
                VALUES (?, 0, ?, 'INIT', NULL, ?, ?, ?)
                """,
                UUID.randomUUID(),
                applicationId,
                UUID.randomUUID(),
                Timestamp.from(NOW),
                Timestamp.from(NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fee_operation_id");
    }

    @Test
    void insert_ShouldRejectRow_WhenFeeOperationIdIsUsedTwice() {
        UUID feeOperationId = UUID.randomUUID();
        insertTransaction(insertApplication(), feeOperationId, "INIT");
        UUID otherApplicationId = insertApplication();

        assertThatThrownBy(() -> insertTransaction(otherApplicationId, feeOperationId, "INIT"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_disbursement_transaction_fee_operation");
    }

    @Test
    void insert_ShouldRejectRow_WhenApplicationAlreadyHasTransaction() {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), "INIT");

        assertThatThrownBy(() -> insertTransaction(applicationId, UUID.randomUUID(), "INIT"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_disbursement_transaction_application");
    }

    @Test
    void insert_ShouldRejectRow_WhenApplicationDoesNotExist() {
        assertThatThrownBy(() -> insertTransaction(UUID.randomUUID(), UUID.randomUUID(), "INIT"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_disbursement_transaction_application");
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private void insertTransaction(UUID applicationId, UUID feeOperationId, String status) {
        jdbcTemplate.update(
                """
                INSERT INTO disbursement_transaction (
                    id, version, loan_application_id, execution_status,
                    fee_operation_id, correlation_id, created_at, updated_at
                )
                VALUES (?, 0, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                applicationId,
                status,
                feeOperationId,
                UUID.randomUUID(),
                Timestamp.from(NOW),
                Timestamp.from(NOW));
    }
}
