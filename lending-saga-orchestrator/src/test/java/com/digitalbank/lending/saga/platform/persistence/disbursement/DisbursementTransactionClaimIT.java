package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies which transactions a worker can claim and what a claim writes. Times are passed in, so
 * the tests do not wait for a lease to end.
 */
class DisbursementTransactionClaimIT extends AbstractSagaSpringBootIT {

    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-11-17T10:01:00Z");
    private static final Duration LEASE_DURATION = Duration.ofSeconds(15);

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Test
    void claimNext_ShouldGiveLeaseToWorker_WhenTransactionIsNew() {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);

        DisbursementTransaction claimed = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(claimed.disbursementTransactionId())
                .isEqualTo(inserted.disbursementTransactionId());
        assertThat(claimed.executionStatus()).isEqualTo(DisbursementExecutionStatus.INIT);
        assertThat(claimed.leaseOwner()).isEqualTo("worker-a");
        assertThat(claimed.leaseUntil()).isEqualTo(CLAIMED_AT.plus(LEASE_DURATION));
        assertThat(claimed.attemptCount()).isEqualTo(1);
        assertThat(claimed.version()).isEqualTo(inserted.version() + 1);
        assertThat(claimed.updatedAt()).isEqualTo(CLAIMED_AT);
    }

    @Test
    void claimNext_ShouldReturnEmpty_WhenNoTransactionExists() {
        assertThat(claim("worker-a", CLAIMED_AT)).isEmpty();
    }

    @Test
    void claimNext_ShouldReturnEmpty_WhenLeaseHasNotEnded() {
        insertTransaction(CREATED_AT);
        claim("worker-a", CLAIMED_AT).orElseThrow();

        Optional<DisbursementTransaction> second =
                claim("worker-b", CLAIMED_AT.plus(LEASE_DURATION).minusSeconds(1));

        assertThat(second).isEmpty();
        assertThat(leaseOwner()).isEqualTo("worker-a");
    }

    @Test
    void claimNext_ShouldClaimAgain_WhenLeaseEndsAtClaimTime() {
        insertTransaction(CREATED_AT);
        claim("worker-a", CLAIMED_AT).orElseThrow();

        Optional<DisbursementTransaction> second =
                claim("worker-b", CLAIMED_AT.plus(LEASE_DURATION));

        assertThat(second).isPresent();
    }

    @Test
    void claimNext_ShouldCountAttemptAndChangeOwner_WhenLeaseHasEnded() {
        insertTransaction(CREATED_AT);
        DisbursementTransaction first = claim("worker-a", CLAIMED_AT).orElseThrow();
        Instant afterLease = CLAIMED_AT.plus(LEASE_DURATION).plusSeconds(1);

        DisbursementTransaction second = claim("worker-b", afterLease).orElseThrow();

        assertThat(second.disbursementTransactionId()).isEqualTo(first.disbursementTransactionId());
        assertThat(second.leaseOwner()).isEqualTo("worker-b");
        assertThat(second.leaseUntil()).isEqualTo(afterLease.plus(LEASE_DURATION));
        assertThat(second.attemptCount()).isEqualTo(2);
        assertThat(second.version()).isEqualTo(first.version() + 1);
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {"COMPLETED", "FAILED"})
    void claimNext_ShouldReturnEmpty_WhenStatusHasNoStep(DisbursementExecutionStatus status) {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(inserted.disbursementTransactionId(), status);

        assertThat(claim("worker-a", CLAIMED_AT)).isEmpty();
    }

    @Test
    void claimNext_ShouldClaimOldestFirst_WhenManyTransactionsAreNew() {
        DisbursementTransaction newer = insertTransaction(CREATED_AT.plusSeconds(10));
        DisbursementTransaction older = insertTransaction(CREATED_AT);

        DisbursementTransaction first = claim("worker-a", CLAIMED_AT).orElseThrow();
        DisbursementTransaction second = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(first.disbursementTransactionId()).isEqualTo(older.disbursementTransactionId());
        assertThat(second.disbursementTransactionId()).isEqualTo(newer.disbursementTransactionId());
    }

    @Test
    void claimNext_ShouldGiveLeaseToWorker_WhenFeeIsCollected() {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(
                inserted.disbursementTransactionId(), DisbursementExecutionStatus.FEE_COLLECTED);

        DisbursementTransaction claimed = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(claimed.executionStatus()).isEqualTo(DisbursementExecutionStatus.FEE_COLLECTED);
        assertThat(claimed.feeTransactionRef()).isEqualTo("FEE-TX-1");
        assertThat(claimed.leaseOwner()).isEqualTo("worker-a");
        assertThat(claimed.attemptCount()).isEqualTo(1);
    }

    @Test
    void claimNext_ShouldClaimOldestFirst_WhenNewAndFeeCollectedAreMixed() {
        DisbursementTransaction newer = insertTransaction(CREATED_AT.plusSeconds(10));
        DisbursementTransaction older = insertTransaction(CREATED_AT);
        changeStatus(older.disbursementTransactionId(), DisbursementExecutionStatus.FEE_COLLECTED);

        DisbursementTransaction first = claim("worker-a", CLAIMED_AT).orElseThrow();
        DisbursementTransaction second = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(first.disbursementTransactionId()).isEqualTo(older.disbursementTransactionId());
        assertThat(second.disbursementTransactionId()).isEqualTo(newer.disbursementTransactionId());
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void claimNext_ShouldGiveLeaseToWorker_WhenCoreStatusHasExpiredLease(
            DisbursementExecutionStatus status) {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(inserted.disbursementTransactionId(), status);
        setLease(inserted.disbursementTransactionId(), "worker-a", CLAIMED_AT.minusSeconds(1));

        DisbursementTransaction claimed = claim("worker-b", CLAIMED_AT).orElseThrow();

        assertThat(claimed.executionStatus()).isEqualTo(status);
        assertThat(claimed.leaseOwner()).isEqualTo("worker-b");
        assertThat(claimed.attemptCount()).isEqualTo(1);
        assertThat(claimed.coreTraceNo()).isNotNull();
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void claimNext_ShouldReturnEmpty_WhenCoreStatusLeaseHasNotEnded(
            DisbursementExecutionStatus status) {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(inserted.disbursementTransactionId(), status);
        setLease(inserted.disbursementTransactionId(), "worker-a", CLAIMED_AT.plusSeconds(1));

        assertThat(claim("worker-b", CLAIMED_AT)).isEmpty();
    }

    @Test
    void claimNext_ShouldReturnEmpty_WhenNextAttemptTimeHasNotCome() {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(inserted.disbursementTransactionId(),
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);
        setNextAttempt(inserted.disbursementTransactionId(), CLAIMED_AT.plusSeconds(1));

        assertThat(claim("worker-a", CLAIMED_AT)).isEmpty();
    }

    @Test
    void claimNext_ShouldKeepNextAttemptTime_WhenNextAttemptTimeIsNow() {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        changeStatus(inserted.disbursementTransactionId(),
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);
        setNextAttempt(inserted.disbursementTransactionId(), CLAIMED_AT);

        DisbursementTransaction claimed = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(claimed.nextAttemptAt()).isEqualTo(CLAIMED_AT);
    }

    @Test
    void claimNext_ShouldClaimOldestFirst_WhenCoreAndNewTransactionsAreMixed() {
        DisbursementTransaction newest = insertTransaction(CREATED_AT.plusSeconds(10));
        DisbursementTransaction dispatching = insertTransaction(CREATED_AT.plusSeconds(5));
        DisbursementTransaction unknown = insertTransaction(CREATED_AT);
        changeStatus(dispatching.disbursementTransactionId(),
                DisbursementExecutionStatus.CORE_DISBURSING);
        changeStatus(unknown.disbursementTransactionId(),
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);

        DisbursementTransaction first = claim("worker-a", CLAIMED_AT).orElseThrow();
        DisbursementTransaction second = claim("worker-a", CLAIMED_AT).orElseThrow();
        DisbursementTransaction third = claim("worker-a", CLAIMED_AT).orElseThrow();

        assertThat(first.disbursementTransactionId())
                .isEqualTo(unknown.disbursementTransactionId());
        assertThat(second.disbursementTransactionId())
                .isEqualTo(dispatching.disbursementTransactionId());
        assertThat(third.disbursementTransactionId())
                .isEqualTo(newest.disbursementTransactionId());
    }

    @Test
    void claimNext_ShouldReuseRefundOperationId_WhenAnotherWorkerClaimsAfterLeaseEnds() {
        DisbursementTransaction inserted = insertTransaction(CREATED_AT);
        UUID refundId = UUID.randomUUID();
        jdbcTemplate.update("""
                UPDATE disbursement_transaction
                SET execution_status = 'FEE_REFUNDING', fee_transaction_ref = 'FEE-1',
                    core_trace_no = ?, core_rejection_code = 'ACCOUNT_CLOSED',
                    refund_operation_id = ?
                WHERE id = ?
                """, UUID.randomUUID(), refundId, inserted.disbursementTransactionId());

        DisbursementTransaction first = claim("worker-a", CLAIMED_AT).orElseThrow();
        assertThat(claim("worker-b", first.leaseUntil().minusSeconds(1))).isEmpty();
        DisbursementTransaction second = claim("worker-b", first.leaseUntil()).orElseThrow();

        assertThat(first.executionStatus()).isEqualTo(DisbursementExecutionStatus.FEE_REFUNDING);
        assertThat(second.executionStatus()).isEqualTo(first.executionStatus());
        assertThat(second.disbursementTransactionId()).isEqualTo(first.disbursementTransactionId());
        assertThat(first.refundOperationId()).isEqualTo(refundId);
        assertThat(second.refundOperationId()).isEqualTo(refundId);
        assertThat(second.leaseOwner()).isEqualTo("worker-b");
        assertThat(second.attemptCount()).isEqualTo(first.attemptCount() + 1);
        assertThat(second.version()).isEqualTo(first.version() + 1);
    }

    private DisbursementTransaction insertTransaction(Instant createdAt) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return store.insert(factory.create(applicationId, UUID.randomUUID(), createdAt));
    }

    private Optional<DisbursementTransaction> claim(String workerId, Instant claimedAt) {
        return store.claimNext(new DisbursementClaimRequest(workerId, claimedAt, LEASE_DURATION));
    }

    // Writes the status with SQL and adds the fields that the status needs.
    // Writes the status with SQL and adds the fields that the status needs.
    private void changeStatus(UUID transactionId, DisbursementExecutionStatus status) {
        boolean failed = status == DisbursementExecutionStatus.FAILED;
        boolean unknown = status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN;
        boolean coreStarted = status == DisbursementExecutionStatus.CORE_DISBURSING
                || unknown
                || status == DisbursementExecutionStatus.COMPLETED;
        boolean completed = status == DisbursementExecutionStatus.COMPLETED;
        jdbcTemplate.update(
                """
                UPDATE disbursement_transaction
                SET execution_status = ?, fee_transaction_ref = ?, failure_reason = ?,
                    core_trace_no = ?, core_reference_no = ?, next_attempt_at = ?
                WHERE id = ?
                """,
                status.name(),
                failed ? null : "FEE-TX-1",
                failed ? "FEE_COLLECTION_DEFINITIVE_FAILURE" : null,
                coreStarted ? UUID.randomUUID() : null,
                completed ? "CORE-1" : null,
                unknown ? Timestamp.from(CREATED_AT) : null,
                transactionId);
    }

    private void setLease(UUID transactionId, String leaseOwner, Instant leaseUntil) {
        jdbcTemplate.update(
                "UPDATE disbursement_transaction SET lease_owner = ?, lease_until = ? "
                        + "WHERE id = ?",
                leaseOwner,
                Timestamp.from(leaseUntil),
                transactionId);
    }

    private void setNextAttempt(UUID transactionId, Instant nextAttemptAt) {
        jdbcTemplate.update(
                "UPDATE disbursement_transaction SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(nextAttemptAt),
                transactionId);
    }

    private String leaseOwner() {
        return jdbcTemplate.queryForObject(
                "SELECT lease_owner FROM disbursement_transaction", String.class);
    }
}
