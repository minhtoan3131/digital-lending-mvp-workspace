package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
                "updated_at",
                "lease_owner",
                "lease_until",
                "attempt_count",
                "fee_transaction_ref",
                "core_trace_no",
                "core_reference_no",
                "core_rejection_code",
                "refund_operation_id",
                "fee_refund_ref",
                "failure_reason",
                "next_attempt_at",
                "operator_review_reason",
                "operator_review_at");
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

    @Test
    void insert_ShouldDefaultAttemptCountToZero_WhenColumnIsLeftOut() {
        UUID applicationId = insertApplication();
        jdbcTemplate.update(
                """
                INSERT INTO disbursement_transaction (
                    id, version, loan_application_id, execution_status,
                    fee_operation_id, correlation_id, created_at, updated_at
                )
                VALUES (?, 0, ?, 'INIT', ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                applicationId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                Timestamp.from(NOW),
                Timestamp.from(NOW));

        Integer attemptCount = jdbcTemplate.queryForObject(
                "SELECT attempt_count FROM disbursement_transaction WHERE loan_application_id = ?",
                Integer.class,
                applicationId);
        assertThat(attemptCount).isZero();
    }

    @Test
    void insert_ShouldRejectRow_WhenAttemptCountIsNegative() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "INIT", null, null, -1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_attempt");
    }

    @Test
    void insert_ShouldRejectRow_WhenOnlyLeaseOwnerIsSet() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "INIT", "worker-a", null, 1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_lease_pair");
    }

    @Test
    void insert_ShouldRejectRow_WhenOnlyLeaseUntilIsSet() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "INIT", null, NOW.plusSeconds(15), 1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_lease_pair");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {"FAILED", "COMPLETED"})
    void insert_ShouldRejectRow_WhenFinishedTransactionHoldsLease(
            DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId,
                UUID.randomUUID(),
                status.name(),
                "worker-a",
                NOW.plusSeconds(15),
                1,
                feeTransactionRefFor(status.name()),
                failureReasonFor(status.name())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_lease_finished");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "FEE_COLLECTED", "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN", "COMPLETED"})
    void insert_ShouldRejectRow_WhenFeeIsCollectedButReferenceIsMissing(
            DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), status.name(), null, null, 1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_fee_ref");
    }

    @Test
    void insert_ShouldRejectRow_WhenFailedTransactionHasNoFailureReason() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "FAILED", null, null, 1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_failure_reason_presence");
    }

    @Test
    void insert_ShouldRejectRow_WhenFailureReasonIsSetOnInit() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId,
                UUID.randomUUID(),
                "INIT",
                null,
                null,
                1,
                null,
                "FEE_COLLECTION_DEFINITIVE_FAILURE"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_failure_reason_presence");
    }

    @Test
    void insert_ShouldRejectRow_WhenFailureReasonIsUnknown() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "FAILED", null, null, 1, null, "OTHER_REASON"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_failure_reason_value");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN", "COMPLETED"})
    void insert_ShouldRejectRow_WhenCoreTraceNoIsMissingAfterCoreTransferStarts(
            DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), status.name(), null, null, 1,
                "FEE-TX-1", null, coreReferenceNoFor(status.name()), null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_core_trace_presence");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "INIT", "FEE_COLLECTED", "FAILED"})
    void insert_ShouldRejectRow_WhenCoreTraceNoIsSetBeforeCoreTransferStarts(
            DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), status.name(), null, null, 1,
                feeTransactionRefFor(status.name()), UUID.randomUUID(), null,
                failureReasonFor(status.name())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_core_trace_presence");
    }

    @Test
    void insert_ShouldRejectRow_WhenCompletedTransactionHasNoCoreReferenceNo() {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), "COMPLETED", null, null, 1,
                "FEE-TX-1", UUID.randomUUID(), null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_core_reference_presence");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void insert_ShouldRejectRow_WhenCoreReferenceNoIsSetBeforeCompleted(
            DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                applicationId, UUID.randomUUID(), status.name(), null, null, 1,
                "FEE-TX-1", UUID.randomUUID(), "CORE-1", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_core_reference_presence");
    }

    @Test
    void insert_ShouldRejectRow_WhenCoreTraceNoIsUsedTwice() {
        UUID coreTraceNo = UUID.randomUUID();
        insertRow(insertApplication(), UUID.randomUUID(), "CORE_DISBURSING", null, null, 1,
                "FEE-TX-1", coreTraceNo, null, null);
        UUID otherApplicationId = insertApplication();

        assertThatThrownBy(() -> insertRow(
                otherApplicationId, UUID.randomUUID(), "CORE_DISBURSING", null, null, 1,
                "FEE-TX-1", coreTraceNo, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_disbursement_transaction_core_trace");
    }

    @Test
    void update_ShouldRejectRow_WhenUnknownTransactionHasNoNextAttempt() {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), "CORE_TIMEOUT_UNKNOWN");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE disbursement_transaction SET next_attempt_at = NULL "
                        + "WHERE loan_application_id = ?",
                applicationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_next_attempt_presence");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = "CORE_TIMEOUT_UNKNOWN", mode = EnumSource.Mode.EXCLUDE)
    void update_ShouldRejectRow_WhenOtherStatusHasNextAttempt(DisbursementExecutionStatus status) {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), status.name());

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE disbursement_transaction SET next_attempt_at = ? "
                        + "WHERE loan_application_id = ?",
                Timestamp.from(NOW),
                applicationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_next_attempt_presence");
    }

    @ParameterizedTest
    @CsvSource({
            "FEE_REFUNDING, fee_transaction_ref, fee_ref",
            "FEE_REFUNDING, core_trace_no, core_trace_presence",
            "FEE_REFUNDING, core_rejection_code, core_rejection_presence",
            "FEE_REFUNDING, refund_operation_id, refund_operation_presence",
            "FAILED, fee_transaction_ref, fee_ref",
            "FAILED, core_trace_no, core_trace_presence",
            "FAILED, core_rejection_code, core_rejection_presence",
            "FAILED, refund_operation_id, refund_operation_presence",
            "FAILED, fee_refund_ref, fee_refund_ref_presence"
    })
    void update_ShouldRejectMissingField_WhenCoreRejected(
            String status, String column, String constraint) {
        UUID applicationId = insertRefundingTransaction(UUID.randomUUID());
        if ("FAILED".equals(status)) {
            jdbcTemplate.update("""
                    UPDATE disbursement_transaction
                    SET execution_status = 'FAILED', failure_reason = 'CORE_REJECTED_FEE_REFUNDED',
                        fee_refund_ref = 'REFUND-1'
                    WHERE loan_application_id = ?
                    """, applicationId);
        }

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE disbursement_transaction SET " + column + " = NULL "
                        + "WHERE loan_application_id = ?", applicationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_" + constraint);
    }

    @ParameterizedTest
    @CsvSource({
            "core_trace_no, core_trace_presence",
            "core_rejection_code, core_rejection_presence",
            "refund_operation_id, refund_operation_presence",
            "fee_refund_ref, fee_refund_ref_presence"
    })
    void update_ShouldRejectRefundField_WhenFailureReasonIsNull(
            String column, String constraint) {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), "INIT");
        Object value = column.endsWith("_id") || column.equals("core_trace_no")
                ? UUID.randomUUID() : "REFUND-1";

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE disbursement_transaction SET " + column + " = ? "
                        + "WHERE loan_application_id = ?", value, applicationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_" + constraint);
    }

    @Test
    void update_ShouldRejectRefundReference_WhenRefundIsStillPending() {
        UUID applicationId = insertRefundingTransaction(UUID.randomUUID());

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE disbursement_transaction SET fee_refund_ref = 'REFUND-1' "
                        + "WHERE loan_application_id = ?", applicationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_fee_refund_ref_presence");
    }

    @Test
    void update_ShouldRejectRefundOperationId_WhenAlreadyUsedByAnotherTicket() {
        UUID refundId = UUID.randomUUID();
        insertRefundingTransaction(refundId);

        assertThatThrownBy(() -> insertRefundingTransaction(refundId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_disbursement_transaction_refund_operation");
    }

    /**
     * Every Java reason is accepted in the one status where it can happen. The test follows the
     * enum, so a new reason without a database rule fails here.
     */
    @ParameterizedTest
    @EnumSource(OperatorReviewReason.class)
    void update_ShouldAcceptOperatorReview_WhenReasonMatchesStatus(OperatorReviewReason reason) {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), reason.waitingStatus().name());

        int updated = setOperatorReview(applicationId, reason.name(), Timestamp.from(NOW));

        assertThat(updated).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "INIT, CORE_OUTCOME_UNRESOLVED",
            "CORE_DISBURSING, CORE_OUTCOME_UNRESOLVED",
            "FEE_REFUNDING, CORE_OUTCOME_UNRESOLVED",
            "CORE_TIMEOUT_UNKNOWN, FEE_REFUND_UNCONFIRMED",
            "CORE_TIMEOUT_UNKNOWN, FEE_REFUND_REQUEST_REJECTED",
            "COMPLETED, FEE_REFUND_UNCONFIRMED",
            "FAILED, FEE_REFUND_UNCONFIRMED",
            "CORE_TIMEOUT_UNKNOWN, UNKNOWN_REASON"
    })
    void update_ShouldRejectOperatorReview_WhenReasonDoesNotMatchStatus(
            String status, String reason) {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), status);

        assertThatThrownBy(() -> setOperatorReview(applicationId, reason, Timestamp.from(NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_operator_review_reason");
    }

    @Test
    void update_ShouldRejectOperatorReview_WhenOnlyOneFieldIsSet() {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), "CORE_TIMEOUT_UNKNOWN");

        assertThatThrownBy(() -> setOperatorReview(applicationId, "CORE_OUTCOME_UNRESOLVED", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_operator_review_pair");
        assertThatThrownBy(() -> setOperatorReview(applicationId, null, Timestamp.from(NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_operator_review_pair");
    }

    /**
     * A worker must never hold a ticket that waits for an operator, or it could keep working on
     * a ticket that automatic work has given up.
     */
    @Test
    void update_ShouldRejectOperatorReview_WhenTransactionHoldsLease() {
        UUID applicationId = insertApplication();
        insertRow(applicationId, UUID.randomUUID(), "CORE_TIMEOUT_UNKNOWN", "worker-a",
                NOW.plusSeconds(15), 1, "FEE-TX-1", null);

        assertThatThrownBy(() -> setOperatorReview(
                applicationId, "CORE_OUTCOME_UNRESOLVED", Timestamp.from(NOW)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_disbursement_transaction_operator_review_lease");
    }

    private int setOperatorReview(UUID applicationId, String reason, Timestamp reviewAt) {
        return jdbcTemplate.update(
                "UPDATE disbursement_transaction "
                        + "SET operator_review_reason = ?, operator_review_at = ? "
                        + "WHERE loan_application_id = ?",
                reason, reviewAt, applicationId);
    }

    private UUID insertRefundingTransaction(UUID refundId) {
        UUID applicationId = insertApplication();
        insertTransaction(applicationId, UUID.randomUUID(), "FEE_REFUNDING");
        jdbcTemplate.update(
                "UPDATE disbursement_transaction SET refund_operation_id = ? "
                        + "WHERE loan_application_id = ?", refundId, applicationId);
        return applicationId;
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private void insertTransaction(UUID applicationId, UUID feeOperationId, String status) {
        insertRow(
                applicationId,
                feeOperationId,
                status,
                null,
                null,
                0,
                feeTransactionRefFor(status),
                failureReasonFor(status));
    }

    private void insertRow(
            UUID applicationId,
            UUID feeOperationId,
            String status,
            String leaseOwner,
            Instant leaseUntil,
            int attemptCount,
            String feeTransactionRef,
            String failureReason) {
        insertRow(
                applicationId,
                feeOperationId,
                status,
                leaseOwner,
                leaseUntil,
                attemptCount,
                feeTransactionRef,
                coreTraceNoFor(status),
                coreReferenceNoFor(status),
                failureReason);
    }

    private void insertRow(
            UUID applicationId,
            UUID feeOperationId,
            String status,
            String leaseOwner,
            Instant leaseUntil,
            int attemptCount,
            String feeTransactionRef,
            UUID coreTraceNo,
            String coreReferenceNo,
            String failureReason) {
        jdbcTemplate.update(
                """
                INSERT INTO disbursement_transaction (
                    id, version, loan_application_id, execution_status,
                    fee_operation_id, correlation_id, created_at, updated_at,
                    lease_owner, lease_until, attempt_count, fee_transaction_ref,
                    core_trace_no, core_reference_no, failure_reason, next_attempt_at,
                    core_rejection_code, refund_operation_id
                )
                VALUES (?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                applicationId,
                status,
                feeOperationId,
                UUID.randomUUID(),
                Timestamp.from(NOW),
                Timestamp.from(NOW),
                leaseOwner,
                leaseUntil == null ? null : Timestamp.from(leaseUntil),
                attemptCount,
                feeTransactionRef,
                coreTraceNo,
                coreReferenceNo,
                failureReason,
                nextAttemptAtFor(status),
                "FEE_REFUNDING".equals(status) ? "ACCOUNT_CLOSED" : null,
                "FEE_REFUNDING".equals(status) ? UUID.randomUUID() : null);
    }

    private static UUID coreTraceNoFor(String status) {
        return Set.of("CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN", "FEE_REFUNDING", "COMPLETED")
                .contains(status)
                ? UUID.randomUUID() : null;
    }

    private static String coreReferenceNoFor(String status) {
        return "COMPLETED".equals(status) ? "CORE-1" : null;
    }

    private static String feeTransactionRefFor(String status) {
        return Set.of("FEE_COLLECTED", "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN",
                "FEE_REFUNDING", "COMPLETED").contains(status) ? "FEE-TX-1" : null;
    }

    private static String failureReasonFor(String status) {
        return "FAILED".equals(status) ? "FEE_COLLECTION_DEFINITIVE_FAILURE" : null;
    }

    private static Timestamp nextAttemptAtFor(String status) {
        return "CORE_TIMEOUT_UNKNOWN".equals(status) ? Timestamp.from(NOW) : null;
    }
}
