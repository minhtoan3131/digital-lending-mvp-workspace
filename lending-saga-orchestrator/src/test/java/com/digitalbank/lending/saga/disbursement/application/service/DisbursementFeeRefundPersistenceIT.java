package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

/** Protects the worker lease and the atomic failure of the ticket and its loan application. */
class DisbursementFeeRefundPersistenceIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-11-17T10:01:00Z");
    private static final String REJECTION_CODE = "ACCOUNT_CLOSED";
    private static final String REFUND_REF = "REFUND-1";

    @Autowired
    private DisbursementTransactionStorePort tickets;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Autowired
    private DisbursementExecutionTransaction transaction;

    @Autowired
    private LoanApplicationStore applications;

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = {"CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void recordCoreRejected_ShouldReleaseLeaseAndKeepApplicationDisbursing(
            DisbursementExecutionStatus coreStatus) {
        DisbursementTransaction ticket = claimCoreTicket(coreStatus);

        transaction.recordCoreRejected(ticket, REJECTION_CODE, NOW);

        Map<String, Object> row = row(ticket);
        assertThat(row)
                .containsEntry("execution_status", "FEE_REFUNDING")
                .containsEntry("core_rejection_code", REJECTION_CODE)
                .containsEntry("core_trace_no", ticket.coreTraceNo())
                .containsEntry("fee_transaction_ref", ticket.feeTransactionRef())
                .containsEntry("fee_refund_ref", null)
                .containsEntry("failure_reason", null)
                .containsEntry("next_attempt_at", null)
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", ticket.version() + 1);
        UUID refundId = (UUID) row.get("refund_operation_id");
        assertThat(refundId).isNotNull();
        assertThat(refundId.version()).isEqualTo(4);
        assertThat(application(ticket).applicationStatus())
                .isEqualTo(LoanApplicationStatus.DISBURSING);

        assertThatThrownBy(() -> transaction.recordCoreRejected(ticket, REJECTION_CODE, NOW))
                .isInstanceOf(StaleDisbursementTransactionException.class);
        assertThat(row(ticket)).isEqualTo(row);
    }

    @Test
    void recordFeeRefunded_ShouldFailTicketAndApplication_WhenWorkerHoldsLease() {
        DisbursementTransaction ticket = claimRefundingTicket();
        LoanApplicationData before = application(ticket);

        transaction.recordFeeRefunded(ticket, REFUND_REF, before, NOW);

        assertThat(row(ticket))
                .containsEntry("execution_status", "FAILED")
                .containsEntry("failure_reason", "CORE_REJECTED_FEE_REFUNDED")
                .containsEntry("fee_refund_ref", REFUND_REF)
                .containsEntry("refund_operation_id", ticket.refundOperationId())
                .containsEntry("core_trace_no", ticket.coreTraceNo())
                .containsEntry("core_rejection_code", ticket.coreRejectionCode())
                .containsEntry("fee_transaction_ref", ticket.feeTransactionRef())
                .containsEntry("lease_owner", null)
                .containsEntry("lease_until", null)
                .containsEntry("version", ticket.version() + 1);
        LoanApplicationData after = application(ticket);
        assertThat(after.applicationStatus()).isEqualTo(LoanApplicationStatus.DISBURSEMENT_FAILED);
        assertThat(after.version()).isEqualTo(before.version() + 1);
        assertThat(tickets.claimNext(new DisbursementClaimRequest(
                "worker-c", NOW, Duration.ofSeconds(15)))).isEmpty();
    }

    @Test
    void recordFeeRefunded_ShouldRollBackTicket_WhenApplicationVersionChanges() {
        DisbursementTransaction ticket = claimRefundingTicket();
        LoanApplicationData stale = application(ticket);
        Map<String, Object> before = row(ticket);
        jdbcTemplate.update("UPDATE loan_application SET version = version + 1 WHERE id = ?",
                stale.loanApplicationId());

        assertThatThrownBy(() -> transaction.recordFeeRefunded(ticket, REFUND_REF, stale, NOW))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);

        assertThat(row(ticket)).isEqualTo(before);
        assertThat(application(ticket).applicationStatus())
                .isEqualTo(LoanApplicationStatus.DISBURSING);
        transaction.recordFeeRefunded(ticket, REFUND_REF, application(ticket), NOW);
        assertThat(row(ticket)).containsEntry("refund_operation_id", ticket.refundOperationId())
                .containsEntry("fee_refund_ref", REFUND_REF);
    }

    @Test
    void recordCoreRejected_ShouldLeaveTicketUnchanged_WhenGuardDoesNotMatch() {
        DisbursementTransaction ticket =
                claimCoreTicket(DisbursementExecutionStatus.CORE_DISBURSING);
        Map<String, Object> before = row(ticket);
        var guard = DisbursementExecutionGuard.from(ticket);

        assertThat(tickets.recordCoreRejected(
                guard(ticket, ticket.version() - 1, ticket.executionStatus(), ticket.leaseOwner()),
                REJECTION_CODE, NOW)).isFalse();
        assertThat(tickets.recordCoreRejected(
                guard(ticket, ticket.version(), ticket.executionStatus(), "other-worker"),
                REJECTION_CODE, NOW)).isFalse();
        assertThat(tickets.recordCoreRejected(
                guard(ticket, ticket.version(), DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
                        ticket.leaseOwner()), REJECTION_CODE, NOW)).isFalse();
        assertThat(tickets.recordCoreRejected(guard, REJECTION_CODE, ticket.leaseUntil()))
                .isFalse();

        assertThat(row(ticket)).isEqualTo(before);
    }

    @Test
    void recordFeeRefunded_ShouldLeaveTicketAndApplicationUnchanged_WhenGuardDoesNotMatch() {
        DisbursementTransaction ticket = claimRefundingTicket();
        LoanApplicationData application = application(ticket);
        Map<String, Object> before = row(ticket);

        assertThat(tickets.recordFeeRefunded(
                guard(ticket, ticket.version() - 1, ticket.executionStatus(), ticket.leaseOwner()),
                REFUND_REF, NOW)).isFalse();
        assertThat(tickets.recordFeeRefunded(
                guard(ticket, ticket.version(), ticket.executionStatus(), "other-worker"),
                REFUND_REF, NOW)).isFalse();
        assertThatThrownBy(() -> transaction.recordFeeRefunded(
                ticket, REFUND_REF, application, ticket.leaseUntil()))
                .isInstanceOf(StaleDisbursementTransactionException.class);
        assertThatThrownBy(() -> tickets.recordFeeRefunded(
                guard(ticket, ticket.version(), DisbursementExecutionStatus.CORE_DISBURSING,
                        ticket.leaseOwner()), REFUND_REF, NOW))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(row(ticket)).isEqualTo(before);
        assertThat(application(ticket).applicationStatus())
                .isEqualTo(LoanApplicationStatus.DISBURSING);
        assertThat(application(ticket).version()).isEqualTo(application.version());
    }

    private DisbursementTransaction claimCoreTicket(DisbursementExecutionStatus status) {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        jdbcTemplate.update("UPDATE loan_application SET application_status = 'DISBURSING' "
                + "WHERE id = ?", applicationId);
        DisbursementTransaction ticket = tickets.insert(
                factory.create(applicationId, UUID.randomUUID(), NOW.minusSeconds(60)));
        jdbcTemplate.update("""
                UPDATE disbursement_transaction
                SET execution_status = ?, fee_transaction_ref = 'FEE-1', core_trace_no = ?,
                    next_attempt_at = ?
                WHERE id = ?
                """, status.name(), UUID.randomUUID(),
                status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN
                        ? Timestamp.from(NOW) : null,
                ticket.disbursementTransactionId());
        return claim("worker-a");
    }

    private DisbursementTransaction claimRefundingTicket() {
        DisbursementTransaction coreTicket =
                claimCoreTicket(DisbursementExecutionStatus.CORE_DISBURSING);
        transaction.recordCoreRejected(coreTicket, REJECTION_CODE, NOW);
        return claim("worker-b");
    }

    private DisbursementTransaction claim(String worker) {
        return tickets.claimNext(new DisbursementClaimRequest(
                worker, NOW, Duration.ofSeconds(15))).orElseThrow();
    }

    private static DisbursementExecutionGuard guard(
            DisbursementTransaction ticket, long version,
            DisbursementExecutionStatus status, String worker) {
        return new DisbursementExecutionGuard(
                ticket.disbursementTransactionId(), version, status, worker);
    }

    private LoanApplicationData application(DisbursementTransaction ticket) {
        return applications.findById(ticket.loanApplicationId()).orElseThrow();
    }

    private Map<String, Object> row(DisbursementTransaction ticket) {
        return jdbcTemplate.queryForMap("SELECT * FROM disbursement_transaction WHERE id = ?",
                ticket.disbursementTransactionId());
    }
}
