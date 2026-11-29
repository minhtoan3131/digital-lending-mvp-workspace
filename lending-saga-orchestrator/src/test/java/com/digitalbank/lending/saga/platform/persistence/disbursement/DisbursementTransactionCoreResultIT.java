package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies the saves of the core transfer step. A save works only for the worker that still holds
 * the lease. Every rejected save must leave the row as it was.
 */
class DisbursementTransactionCoreResultIT extends AbstractSagaSpringBootIT {

    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-11-17T10:01:00Z");
    private static final Instant LEASE_UNTIL = CLAIMED_AT.plusSeconds(15);
    private static final Instant NEXT_ATTEMPT_AT = CLAIMED_AT.plusSeconds(7);
    private static final String FEE_TRANSACTION_REF = "FEE-TX-1";
    private static final String CORE_REFERENCE_NO = "CORE-7d0f3b0a2c9e4f51";

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Test
    void recordCoreDispatching_ShouldStoreTraceNoAndKeepLease_WhenWorkerHoldsLease() {
        DisbursementExecutionGuard guard = feeCollectedTransaction("worker-a");
        UUID coreTraceNo = UUID.randomUUID();

        Optional<DisbursementTransaction> saved =
                store.recordCoreDispatching(guard, coreTraceNo, CLAIMED_AT.plusSeconds(1));

        assertThat(saved).isPresent();
        DisbursementTransaction transaction = saved.get();
        assertThat(transaction.executionStatus())
                .isEqualTo(DisbursementExecutionStatus.CORE_DISBURSING);
        assertThat(transaction.coreTraceNo()).isEqualTo(coreTraceNo);
        assertThat(transaction.coreReferenceNo()).isNull();
        assertThat(transaction.feeTransactionRef()).isEqualTo(FEE_TRANSACTION_REF);
        assertThat(transaction.leaseOwner()).isEqualTo("worker-a");
        assertThat(transaction.leaseUntil()).isEqualTo(LEASE_UNTIL);
        assertThat(transaction.version()).isEqualTo(guard.expectedVersion() + 1);
        assertThat(row(guard.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("core_trace_no", coreTraceNo)
                .containsEntry("lease_owner", "worker-a")
                .containsEntry("lease_until", Timestamp.from(LEASE_UNTIL));
    }

    @Test
    void recordCoreDispatching_ShouldReturnEmptyAndKeepTraceNo_WhenGuardIsUsedTwice() {
        DisbursementExecutionGuard guard = feeCollectedTransaction("worker-a");
        UUID firstTraceNo = UUID.randomUUID();
        store.recordCoreDispatching(guard, firstTraceNo, CLAIMED_AT.plusSeconds(1));

        Optional<DisbursementTransaction> second =
                store.recordCoreDispatching(guard, UUID.randomUUID(), CLAIMED_AT.plusSeconds(2));

        assertThat(second).isEmpty();
        assertThat(row(guard.disbursementTransactionId()))
                .containsEntry("core_trace_no", firstTraceNo)
                .containsEntry("version", guard.expectedVersion() + 1);
    }

    @Test
    void recordCoreDispatching_ShouldLetOnlyNewHolderSave_WhenAnotherWorkerClaimedAfterLeaseEnded() {
        DisbursementExecutionGuard guardA = feeCollectedTransaction("worker-a");
        Instant afterLease = LEASE_UNTIL.plusSeconds(1);
        long versionB = reassignLease(
                guardA.disbursementTransactionId(), "worker-b", afterLease.plusSeconds(15));
        DisbursementExecutionGuard guardB = new DisbursementExecutionGuard(
                guardA.disbursementTransactionId(),
                versionB,
                DisbursementExecutionStatus.FEE_COLLECTED,
                "worker-b");

        Optional<DisbursementTransaction> savedByA = store.recordCoreDispatching(
                guardA, UUID.randomUUID(), afterLease.plusSeconds(1));

        assertThat(savedByA).isEmpty();
        assertThat(row(guardA.disbursementTransactionId()))
                .containsEntry("execution_status", "FEE_COLLECTED")
                .containsEntry("core_trace_no", null)
                .containsEntry("lease_owner", "worker-b");

        UUID coreTraceNo = UUID.randomUUID();
        Optional<DisbursementTransaction> savedByB =
                store.recordCoreDispatching(guardB, coreTraceNo, afterLease.plusSeconds(2));

        assertThat(savedByB).isPresent();
        assertThat(row(guardA.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("core_trace_no", coreTraceNo);
    }

    @Test
    void recordCoreDispatching_ShouldReturnEmpty_WhenLeaseEndsAtSaveTime() {
        DisbursementExecutionGuard guard = feeCollectedTransaction("worker-a");

        Optional<DisbursementTransaction> saved =
                store.recordCoreDispatching(guard, UUID.randomUUID(), LEASE_UNTIL);

        assertThat(saved).isEmpty();
        assertThat(row(guard.disbursementTransactionId()))
                .containsEntry("execution_status", "FEE_COLLECTED")
                .containsEntry("core_trace_no", null)
                .containsEntry("version", guard.expectedVersion());
    }

    @Test
    void recordCoreDispatching_ShouldRejectGuard_WhenStatusIsNotFeeCollected() {
        DisbursementExecutionGuard feeCollected = feeCollectedTransaction("worker-a");
        DisbursementExecutionGuard initGuard = new DisbursementExecutionGuard(
                feeCollected.disbursementTransactionId(),
                feeCollected.expectedVersion(),
                DisbursementExecutionStatus.INIT,
                "worker-a");
        UUID coreTraceNo = UUID.randomUUID();
        Instant saveTime = CLAIMED_AT.plusSeconds(1);

        assertThatThrownBy(() -> store.recordCoreDispatching(initGuard, coreTraceNo, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(feeCollected.disbursementTransactionId()))
                .containsEntry("execution_status", "FEE_COLLECTED")
                .containsEntry("core_trace_no", null);
    }

    @Test
    void recordCoreBooked_ShouldCompleteAndKeepFeeReference_WhenWorkerHoldsLease() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");

        boolean saved = store.recordCoreBooked(
                DisbursementExecutionGuard.from(dispatching),
                CORE_REFERENCE_NO,
                CLAIMED_AT.plusSeconds(2));

        assertThat(saved).isTrue();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "COMPLETED")
                .containsEntry("core_reference_no", CORE_REFERENCE_NO)
                .containsEntry("core_trace_no", dispatching.coreTraceNo())
                .containsEntry("fee_transaction_ref", FEE_TRANSACTION_REF)
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", dispatching.version() + 1);
    }

    @Test
    void recordCoreOutcomeUnknown_ShouldMarkUnknownAndKeepFeeReference_WhenWorkerHoldsLease() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");

        boolean saved = store.recordCoreOutcomeUnknown(
                DisbursementExecutionGuard.from(dispatching),
                NEXT_ATTEMPT_AT,
                CLAIMED_AT.plusSeconds(2));

        assertThat(saved).isTrue();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_TIMEOUT_UNKNOWN")
                .containsEntry("next_attempt_at", Timestamp.from(NEXT_ATTEMPT_AT))
                .containsEntry("core_reference_no", null)
                .containsEntry("core_trace_no", dispatching.coreTraceNo())
                .containsEntry("fee_transaction_ref", FEE_TRANSACTION_REF)
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", dispatching.version() + 1);
    }

    @Test
    void recordCoreBooked_ShouldReturnFalse_WhenLeaseEndsAtSaveTime() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");

        boolean saved = store.recordCoreBooked(
                DisbursementExecutionGuard.from(dispatching),
                CORE_REFERENCE_NO,
                dispatching.leaseUntil());

        assertThat(saved).isFalse();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("core_reference_no", null)
                .containsEntry("lease_owner", "worker-a")
                .containsEntry("version", dispatching.version());
    }

    @Test
    void recordCoreOutcomeUnknown_ShouldReturnFalse_WhenLeaseEndsAtSaveTime() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");

        boolean saved = store.recordCoreOutcomeUnknown(
                DisbursementExecutionGuard.from(dispatching),
                NEXT_ATTEMPT_AT,
                dispatching.leaseUntil());

        assertThat(saved).isFalse();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("next_attempt_at", null)
                .containsEntry("lease_owner", "worker-a")
                .containsEntry("version", dispatching.version());
    }

    @Test
    void recordCoreBooked_ShouldReturnFalse_WhenAnotherWorkerHoldsLease() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");
        Instant afterLease = dispatching.leaseUntil().plusSeconds(1);
        reassignLease(dispatching.disbursementTransactionId(), "worker-b", afterLease.plusSeconds(15));

        boolean saved = store.recordCoreBooked(
                DisbursementExecutionGuard.from(dispatching),
                CORE_REFERENCE_NO,
                afterLease.plusSeconds(1));

        assertThat(saved).isFalse();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING")
                .containsEntry("core_reference_no", null)
                .containsEntry("lease_owner", "worker-b");
    }

    @Test
    void recordCoreBooked_ShouldReturnFalse_WhenResultWasAlreadyStored() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(dispatching);
        store.recordCoreOutcomeUnknown(guard, NEXT_ATTEMPT_AT, CLAIMED_AT.plusSeconds(2));

        boolean savedAgain =
                store.recordCoreBooked(guard, CORE_REFERENCE_NO, CLAIMED_AT.plusSeconds(3));

        assertThat(savedAgain).isFalse();
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_TIMEOUT_UNKNOWN")
                .containsEntry("core_reference_no", null);
    }

    @Test
    void recordCoreBooked_ShouldRejectValue_WhenReferenceIsTooLong() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(dispatching);
        String tooLong = "c".repeat(65);
        Instant saveTime = CLAIMED_AT.plusSeconds(2);

        assertThatThrownBy(() -> store.recordCoreBooked(guard, tooLong, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING");
    }

    @Test
    void recordCoreBooked_ShouldRejectGuard_WhenStatusIsNotWaitingForCore() {
        DisbursementExecutionGuard feeCollected = feeCollectedTransaction("worker-a");
        Instant saveTime = CLAIMED_AT.plusSeconds(2);

        assertThatThrownBy(() -> store.recordCoreBooked(feeCollected, CORE_REFERENCE_NO, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(feeCollected.disbursementTransactionId()))
                .containsEntry("execution_status", "FEE_COLLECTED");
    }

    @Test
    void recordCoreOutcomeUnknown_ShouldSetNewNextAttempt_WhenTicketIsAlreadyUnknown() {
        DisbursementExecutionGuard guard = unknownGuard("worker-b");
        Instant saveTime = NEXT_ATTEMPT_AT.plusSeconds(1);
        Instant newNextAttemptAt = saveTime.plusSeconds(5);

        boolean saved = store.recordCoreOutcomeUnknown(guard, newNextAttemptAt, saveTime);

        assertThat(saved).isTrue();
        assertThat(row(guard.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_TIMEOUT_UNKNOWN")
                .containsEntry("next_attempt_at", Timestamp.from(newNextAttemptAt))
                .containsEntry("lease_owner", null)
                .containsEntry("version", guard.expectedVersion() + 1);
    }

    @Test
    void recordCoreBooked_ShouldCompleteAndClearNextAttempt_WhenTicketIsUnknown() {
        DisbursementExecutionGuard guard = unknownGuard("worker-b");

        boolean saved = store.recordCoreBooked(
                guard, CORE_REFERENCE_NO, NEXT_ATTEMPT_AT.plusSeconds(1));

        assertThat(saved).isTrue();
        assertThat(row(guard.disbursementTransactionId()))
                .containsEntry("execution_status", "COMPLETED")
                .containsEntry("core_reference_no", CORE_REFERENCE_NO)
                .containsEntry("next_attempt_at", null)
                .containsEntry("lease_owner", null);
    }

    /**
     * Two workers may both think they hold one ticket. Only the current holder can save.
     */
    @Test
    void recordCoreBooked_ShouldLetOnlyNewHolderSave_WhenAnotherWorkerClaimedUnknownTicket() {
        DisbursementExecutionGuard guardB = unknownGuard("worker-b");
        UUID transactionId = guardB.disbursementTransactionId();
        Instant afterLease = NEXT_ATTEMPT_AT.plusSeconds(16);
        long versionC = reassignLease(transactionId, "worker-c", afterLease.plusSeconds(15));
        DisbursementExecutionGuard guardC = new DisbursementExecutionGuard(
                transactionId,
                versionC,
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
                "worker-c");
        Instant saveTime = afterLease.plusSeconds(1);

        assertThat(store.recordCoreBooked(guardB, CORE_REFERENCE_NO, saveTime)).isFalse();
        assertThat(store.recordCoreOutcomeUnknown(guardB, saveTime.plusSeconds(5), saveTime))
                .isFalse();
        assertThat(store.recordCoreBooked(guardC, CORE_REFERENCE_NO, saveTime)).isTrue();
    }

    @Test
    void recordCoreOutcomeUnknown_ShouldRejectValue_WhenNextAttemptIsNull() {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(dispatching);
        Instant saveTime = CLAIMED_AT.plusSeconds(2);

        assertThatThrownBy(() -> store.recordCoreOutcomeUnknown(guard, null, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(dispatching.disbursementTransactionId()))
                .containsEntry("execution_status", "CORE_DISBURSING");
    }

    @Test
    void recordCoreOutcomeUnknown_ShouldRejectGuard_WhenStatusIsNotWaitingForCore() {
        DisbursementExecutionGuard feeCollected = feeCollectedTransaction("worker-a");
        Instant saveTime = CLAIMED_AT.plusSeconds(2);

        assertThatThrownBy(() -> store.recordCoreOutcomeUnknown(
                feeCollected, NEXT_ATTEMPT_AT, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(feeCollected.disbursementTransactionId()))
                .containsEntry("execution_status", "FEE_COLLECTED");
    }

    // Writes the state with SQL: a FEE_COLLECTED transaction that has a lease is hard to reach
    // through the store.
    private DisbursementExecutionGuard feeCollectedTransaction(String leaseOwner) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        DisbursementTransaction inserted =
                store.insert(factory.create(applicationId, UUID.randomUUID(), CREATED_AT));
        jdbcTemplate.update(
                """
                UPDATE disbursement_transaction
                SET execution_status = 'FEE_COLLECTED',
                    fee_transaction_ref = ?,
                    lease_owner = ?,
                    lease_until = ?,
                    attempt_count = 1,
                    version = version + 1
                WHERE id = ?
                """,
                FEE_TRANSACTION_REF,
                leaseOwner,
                Timestamp.from(LEASE_UNTIL),
                inserted.disbursementTransactionId());
        return new DisbursementExecutionGuard(
                inserted.disbursementTransactionId(),
                inserted.version() + 1,
                DisbursementExecutionStatus.FEE_COLLECTED,
                leaseOwner);
    }

    private DisbursementTransaction coreDispatchingTransaction(String leaseOwner) {
        return store.recordCoreDispatching(
                        feeCollectedTransaction(leaseOwner),
                        UUID.randomUUID(),
                        CLAIMED_AT.plusSeconds(1))
                .orElseThrow();
    }

    // An unknown ticket with a new lease, set with SQL.
    private DisbursementExecutionGuard unknownGuard(String leaseOwner) {
        DisbursementTransaction dispatching = coreDispatchingTransaction("worker-a");
        store.recordCoreOutcomeUnknown(
                DisbursementExecutionGuard.from(dispatching),
                NEXT_ATTEMPT_AT,
                CLAIMED_AT.plusSeconds(2));
        long version = reassignLease(
                dispatching.disbursementTransactionId(),
                leaseOwner,
                NEXT_ATTEMPT_AT.plusSeconds(15));
        return new DisbursementExecutionGuard(
                dispatching.disbursementTransactionId(),
                version,
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
                leaseOwner);
    }

    // Gives the lease to another worker, as a new claim does. Returns the new version.
    private long reassignLease(UUID transactionId, String leaseOwner, Instant leaseUntil) {
        jdbcTemplate.update(
                """
                UPDATE disbursement_transaction
                SET lease_owner = ?,
                    lease_until = ?,
                    attempt_count = attempt_count + 1,
                    version = version + 1
                WHERE id = ?
                """,
                leaseOwner,
                Timestamp.from(leaseUntil),
                transactionId);
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM disbursement_transaction WHERE id = ?",
                Long.class,
                transactionId);
        return version;
    }

    private Map<String, Object> row(UUID transactionId) {
        return jdbcTemplate.queryForMap(
                """
                SELECT execution_status, fee_transaction_ref, core_trace_no, core_reference_no,
                       lease_owner, lease_until, next_attempt_at, version
                FROM disbursement_transaction
                WHERE id = ?
                """,
                transactionId);
    }
}
