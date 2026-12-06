package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects the operator review flag: it stops automatic work without changing what the ticket
 * already knows, and workers never claim a flagged ticket until an operator clears the flag.
 */
class DisbursementOperatorReviewIT extends AbstractSagaSpringBootIT {

    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-17T10:30:00Z");
    private static final Duration LEASE_DURATION = Duration.ofSeconds(15);

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    /**
     * The flag keeps the status, the next check time and every saved reference, so an operator
     * sees exactly where automatic work stopped.
     */
    @ParameterizedTest
    @EnumSource(OperatorReviewReason.class)
    void recordOperatorReview_ShouldKeepTicketFactsAndReleaseLease(OperatorReviewReason reason) {
        insertTicket(reason.waitingStatus(), CREATED_AT);
        DisbursementTransaction ticket = claim("worker-a", NOW);
        Map<String, Object> before = row(ticket);

        boolean saved = store.recordOperatorReview(
                DisbursementExecutionGuard.from(ticket), reason, NOW);

        assertThat(saved).isTrue();
        Map<String, Object> after = row(ticket);
        assertThat(after)
                .containsEntry("operator_review_reason", reason.name())
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", ticket.version() + 1);
        assertThat(((Timestamp) after.get("operator_review_at")).toInstant()).isEqualTo(NOW);
        assertThat(withoutWorkerColumns(after)).isEqualTo(withoutWorkerColumns(before));
    }

    @Test
    void claimNext_ShouldNeverGiveFlaggedTicket_WhenItWouldOtherwiseBeDue() {
        insertTicket(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, CREATED_AT);
        DisbursementTransaction ticket = claim("worker-a", NOW);
        store.recordOperatorReview(DisbursementExecutionGuard.from(ticket),
                OperatorReviewReason.CORE_OUTCOME_UNRESOLVED, NOW);

        assertThat(store.claimNext(request("worker-b", NOW.plus(Duration.ofDays(1))))).isEmpty();
    }

    @Test
    void claimNext_ShouldSkipFlaggedTicketAndGiveNextOne_WhenOlderTicketWaitsForOperator() {
        insertTicket(DisbursementExecutionStatus.FEE_REFUNDING, CREATED_AT);
        DisbursementTransaction older = claim("worker-a", NOW);
        store.recordOperatorReview(DisbursementExecutionGuard.from(older),
                OperatorReviewReason.FEE_REFUND_UNCONFIRMED, NOW);
        DisbursementTransaction newer = insertTicket(
                DisbursementExecutionStatus.FEE_REFUNDING, CREATED_AT.plusSeconds(1));

        DisbursementTransaction claimed = claim("worker-b", NOW);

        assertThat(claimed.disbursementTransactionId())
                .isEqualTo(newer.disbursementTransactionId());
    }

    /**
     * Clearing the flag is how an operator gives the ticket back to the workers. It continues
     * from the step where it stopped.
     */
    @Test
    void claimNext_ShouldGiveTicketAgain_WhenOperatorClearsTheFlag() {
        insertTicket(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, CREATED_AT);
        DisbursementTransaction ticket = claim("worker-a", NOW);
        store.recordOperatorReview(DisbursementExecutionGuard.from(ticket),
                OperatorReviewReason.CORE_OUTCOME_UNRESOLVED, NOW);

        jdbcTemplate.update("""
                UPDATE disbursement_transaction
                SET operator_review_reason = NULL, operator_review_at = NULL
                WHERE id = ?
                """, ticket.disbursementTransactionId());

        DisbursementTransaction reclaimed = claim("worker-b", NOW.plusSeconds(1));
        assertThat(reclaimed.executionStatus())
                .isEqualTo(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN);
        assertThat(reclaimed.coreTraceNo()).isEqualTo(ticket.coreTraceNo());
        assertThat(reclaimed.waitsForOperator()).isFalse();
    }

    @Test
    void recordOperatorReview_ShouldChangeNothing_WhenWorkerNoLongerHoldsTheTicket() {
        insertTicket(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, CREATED_AT);
        DisbursementTransaction ticket = claim("worker-a", NOW);
        OperatorReviewReason reason = OperatorReviewReason.CORE_OUTCOME_UNRESOLVED;
        Map<String, Object> before = row(ticket);

        assertThat(store.recordOperatorReview(
                guard(ticket, ticket.version() - 1, "worker-a"), reason, NOW)).isFalse();
        assertThat(store.recordOperatorReview(
                guard(ticket, ticket.version(), "worker-b"), reason, NOW)).isFalse();
        assertThat(store.recordOperatorReview(
                DisbursementExecutionGuard.from(ticket), reason, ticket.leaseUntil())).isFalse();

        assertThat(row(ticket)).isEqualTo(before);
    }

    @Test
    void recordOperatorReview_ShouldRejectCall_WhenReasonDoesNotFitTheGuard() {
        insertTicket(DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, CREATED_AT);
        DisbursementTransaction ticket = claim("worker-a", NOW);
        DisbursementExecutionGuard guard = DisbursementExecutionGuard.from(ticket);
        Map<String, Object> before = row(ticket);

        assertThatThrownBy(() -> store.recordOperatorReview(
                guard, OperatorReviewReason.FEE_REFUND_UNCONFIRMED, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.recordOperatorReview(guard, null, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("reason must not be null");

        assertThat(row(ticket)).isEqualTo(before);
    }

    /**
     * Inserts a ticket in the given status with the references the database requires for it.
     */
    private DisbursementTransaction insertTicket(
            DisbursementExecutionStatus status, Instant createdAt) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        DisbursementTransaction ticket = store.insert(
                factory.create(applicationId, UUID.randomUUID(), createdAt));
        boolean refunding = status == DisbursementExecutionStatus.FEE_REFUNDING;
        jdbcTemplate.update("""
                UPDATE disbursement_transaction
                SET execution_status = ?, fee_transaction_ref = 'FEE-1', core_trace_no = ?,
                    next_attempt_at = ?, core_rejection_code = ?, refund_operation_id = ?
                WHERE id = ?
                """,
                status.name(),
                UUID.randomUUID(),
                refunding ? null : Timestamp.from(createdAt),
                refunding ? "ACCOUNT_CLOSED" : null,
                refunding ? UUID.randomUUID() : null,
                ticket.disbursementTransactionId());
        return ticket;
    }

    private DisbursementTransaction claim(String worker, Instant claimedAt) {
        return store.claimNext(request(worker, claimedAt)).orElseThrow();
    }

    private static DisbursementClaimRequest request(String worker, Instant claimedAt) {
        return new DisbursementClaimRequest(worker, claimedAt, LEASE_DURATION);
    }

    private static DisbursementExecutionGuard guard(
            DisbursementTransaction ticket, long version, String worker) {
        return new DisbursementExecutionGuard(
                ticket.disbursementTransactionId(), version, ticket.executionStatus(), worker);
    }

    private Map<String, Object> row(DisbursementTransaction ticket) {
        return jdbcTemplate.queryForMap("SELECT * FROM disbursement_transaction WHERE id = ?",
                ticket.disbursementTransactionId());
    }

    private static Map<String, Object> withoutWorkerColumns(Map<String, Object> row) {
        Map<String, Object> facts = new HashMap<>(row);
        for (String column : new String[] {"operator_review_reason", "operator_review_at",
                "lease_owner", "lease_until", "version", "updated_at"}) {
            facts.remove(column);
        }
        return facts;
    }
}
