package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies that a result is saved only by the worker that still holds the lease. Every rejected
 * save must leave the row as it was.
 */
class DisbursementTransactionResultIT extends AbstractSagaSpringBootIT {

    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-11-17T10:01:00Z");
    private static final Duration LEASE_DURATION = Duration.ofSeconds(15);
    private static final String FEE_TRANSACTION_REF = "FEE-TX-1";

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Test
    void recordFeeCollected_ShouldStoreResultAndReleaseLease_WhenWorkerHoldsLease() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");

        boolean saved = store.recordFeeCollected(
                DisbursementExecutionGuard.from(claimed),
                FEE_TRANSACTION_REF,
                CLAIMED_AT.plusSeconds(5));

        assertThat(saved).isTrue();
        assertThat(row(claimed))
                .containsEntry("execution_status", "FEE_COLLECTED")
                .containsEntry("fee_transaction_ref", FEE_TRANSACTION_REF)
                .containsEntry("failure_reason", null)
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", claimed.version() + 1);
    }

    @Test
    void recordFeeDeclined_ShouldFailTransactionAndReleaseLease_WhenWorkerHoldsLease() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");

        boolean saved = store.recordFeeDeclined(
                DisbursementExecutionGuard.from(claimed),
                DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE,
                CLAIMED_AT.plusSeconds(5));

        assertThat(saved).isTrue();
        assertThat(row(claimed))
                .containsEntry("execution_status", "FAILED")
                .containsEntry("failure_reason", "FEE_COLLECTION_DEFINITIVE_FAILURE")
                .containsEntry("fee_transaction_ref", null)
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", claimed.version() + 1);
    }

    @Test
    void recordFeeCollected_ShouldReturnFalse_WhenAnotherWorkerClaimedAfterLeaseEnded() {
        DisbursementTransaction claimedByA = insertAndClaim("worker-a");
        Instant afterLease = CLAIMED_AT.plus(LEASE_DURATION).plusSeconds(1);
        DisbursementTransaction claimedByB = claim("worker-b", afterLease).orElseThrow();

        boolean savedByA = store.recordFeeCollected(
                DisbursementExecutionGuard.from(claimedByA),
                FEE_TRANSACTION_REF,
                afterLease.plusSeconds(1));

        assertThat(savedByA).isFalse();
        assertThat(row(claimedByB))
                .containsEntry("execution_status", "INIT")
                .containsEntry("lease_owner", "worker-b")
                .containsEntry("fee_transaction_ref", null);

        boolean savedByB = store.recordFeeCollected(
                DisbursementExecutionGuard.from(claimedByB),
                FEE_TRANSACTION_REF,
                afterLease.plusSeconds(2));

        assertThat(savedByB).isTrue();
        assertThat(row(claimedByB)).containsEntry("execution_status", "FEE_COLLECTED");
    }

    @Test
    void recordFeeCollected_ShouldReturnFalse_WhenLeaseEndsAtSaveTime() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");

        boolean saved = store.recordFeeCollected(
                DisbursementExecutionGuard.from(claimed),
                FEE_TRANSACTION_REF,
                claimed.leaseUntil());

        assertThat(saved).isFalse();
        assertThat(row(claimed))
                .containsEntry("execution_status", "INIT")
                .containsEntry("lease_owner", "worker-a")
                .containsEntry("fee_transaction_ref", null)
                .containsEntry("version", claimed.version());
    }

    @Test
    void recordFeeDeclined_ShouldReturnFalse_WhenLeaseEndsAtSaveTime() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");

        boolean saved = store.recordFeeDeclined(
                DisbursementExecutionGuard.from(claimed),
                DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE,
                claimed.leaseUntil());

        assertThat(saved).isFalse();
        assertThat(row(claimed))
                .containsEntry("execution_status", "INIT")
                .containsEntry("failure_reason", null)
                .containsEntry("lease_owner", "worker-a")
                .containsEntry("version", claimed.version());
    }

    @Test
    void recordFeeCollected_ShouldReturnFalse_WhenVersionIsOld() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");
        DisbursementExecutionGuard oldVersion = new DisbursementExecutionGuard(
                claimed.disbursementTransactionId(),
                claimed.version() - 1,
                DisbursementExecutionStatus.INIT,
                "worker-a");

        boolean saved = store.recordFeeCollected(
                oldVersion, FEE_TRANSACTION_REF, CLAIMED_AT.plusSeconds(5));

        assertThat(saved).isFalse();
        assertThat(row(claimed)).containsEntry("execution_status", "INIT");
    }

    @Test
    void recordFeeCollected_ShouldReturnFalse_WhenResultWasAlreadyStored() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(claimed);
        store.recordFeeCollected(guard, FEE_TRANSACTION_REF, CLAIMED_AT.plusSeconds(5));

        boolean savedAgain = store.recordFeeDeclined(
                guard,
                DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE,
                CLAIMED_AT.plusSeconds(6));

        assertThat(savedAgain).isFalse();
        assertThat(row(claimed))
                .containsEntry("execution_status", "FEE_COLLECTED")
                .containsEntry("failure_reason", null);
    }

    @Test
    void recordFeeCollected_ShouldRejectValue_WhenFeeTransactionRefIsTooLong() {
        DisbursementTransaction claimed = insertAndClaim("worker-a");
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(claimed);
        String tooLong = "r".repeat(65);
        Instant saveTime = CLAIMED_AT.plusSeconds(5);

        assertThatThrownBy(() -> store.recordFeeCollected(guard, tooLong, saveTime))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(row(claimed)).containsEntry("execution_status", "INIT");
    }

    private DisbursementTransaction insertAndClaim(String workerId) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        store.insert(factory.create(applicationId, UUID.randomUUID(), CREATED_AT));
        return claim(workerId, CLAIMED_AT).orElseThrow();
    }

    private Optional<DisbursementTransaction> claim(String workerId, Instant claimedAt) {
        return store.claimNext(new DisbursementClaimRequest(workerId, claimedAt, LEASE_DURATION));
    }

    private Map<String, Object> row(DisbursementTransaction transaction) {
        return jdbcTemplate.queryForMap(
                """
                SELECT execution_status, fee_transaction_ref, failure_reason,
                       lease_owner, lease_until, version
                FROM disbursement_transaction
                WHERE id = ?
                """,
                transaction.disbursementTransactionId());
    }
}
