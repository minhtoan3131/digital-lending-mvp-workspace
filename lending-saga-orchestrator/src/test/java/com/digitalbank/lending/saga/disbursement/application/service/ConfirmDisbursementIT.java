package com.digitalbank.lending.saga.disbursement.application.service;

import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.APPROVED_AMOUNT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CIF_CODE;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CORRELATION_ID;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CUSTOMER_SUBJECT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.command;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.commandFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects the saved result of a confirmation on a real database: one ticket, one record, one
 * state change, a stable replay, and no audit event when nothing was rejected.
 */
class ConfirmDisbursementIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Autowired
    private ConfirmDisbursementUseCase useCase;

    @Autowired
    private DisbursementTransactionStorePort ticketStore;

    @Autowired
    private GetLoanApplicationUseCase getUseCase;

    @Autowired
    private DisbursementTransactionFactory ticketFactory;

    @Test
    void confirm_ShouldSaveTicketRecordAndStartDisbursement_WhenApplicationIsApprovedAndSigned() {
        UUID applicationId = insertApplication();

        ConfirmDisbursementResult result = useCase.confirm(command(applicationId));

        UUID ticketId = jdbcTemplate.queryForObject(
                "SELECT id FROM disbursement_transaction WHERE loan_application_id = ?",
                UUID.class,
                applicationId);
        Map<String, Object> record = jdbcTemplate.queryForMap(
                "SELECT processing_status, resource_type, resource_id FROM idempotency_record");
        assertThat(result.replayed()).isFalse();
        assertThat(result.acceptance().loanApplicationId()).isEqualTo(applicationId);
        assertThat(result.acceptance().applicationStatus())
                .isEqualTo(LoanApplicationStatus.DISBURSING);
        assertThat(result.acceptance().disbursementTransactionId()).isEqualTo(ticketId);
        assertThat(ticketStatus(applicationId)).isEqualTo("INIT");
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
        assertThat(record.get("processing_status")).isEqualTo("COMPLETED");
        assertThat(record.get("resource_type")).isEqualTo("DISBURSEMENT_TRANSACTION");
        assertThat(record.get("resource_id")).isEqualTo(ticketId);
        assertThat(count("security_audit_event")).isZero();
    }

    /**
     * Protects the link between the two customer views on a real database: after a confirmation,
     * reading the application returns the same disbursement transaction ID as the confirmation.
     */
    @Test
    void get_ShouldReturnConfirmedDisbursementTransactionId_WhenApplicationIsDisbursing() {
        UUID applicationId = insertApplication();

        ConfirmDisbursementResult confirmed = useCase.confirm(command(applicationId));
        GetLoanApplicationResult read = getUseCase.get(new GetLoanApplicationQuery(
                applicationId, CUSTOMER_SUBJECT, CIF_CODE, CORRELATION_ID));

        assertThat(read.applicationStatus()).isEqualTo(LoanApplicationStatus.DISBURSING);
        assertThat(read.disbursementTransactionId())
                .isEqualTo(confirmed.acceptance().disbursementTransactionId());
    }

    @Test
    void confirm_ShouldReplayFirstResult_WhenSameRequestIsSentAfterApplicationMoved() {
        UUID applicationId = insertApplication();
        ConfirmDisbursementResult first = useCase.confirm(command(applicationId));
        jdbcTemplate.update(
                "UPDATE loan_application SET application_status = 'DISBURSED' WHERE id = ?",
                applicationId);

        ConfirmDisbursementResult replay = useCase.confirm(command(applicationId));

        assertThat(replay.replayed()).isTrue();
        assertThat(replay.acceptance()).isEqualTo(first.acceptance());
        assertThat(replay.acceptance().applicationStatus())
                .isEqualTo(LoanApplicationStatus.DISBURSING);
        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(count("security_audit_event")).isZero();
    }

    @Test
    void confirm_ShouldKeepSameTicketAndFeeOperationId_WhenSameRequestIsSentAgain() {
        UUID applicationId = insertApplication();
        useCase.confirm(command(applicationId));
        UUID feeOperationIdBefore = feeOperationId(applicationId);

        useCase.confirm(command(applicationId));

        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(feeOperationId(applicationId)).isEqualTo(feeOperationIdBefore);
        assertThat(count("idempotency_record")).isEqualTo(1);
    }

    @Test
    void confirm_ShouldRejectWithoutChange_WhenSameKeyIsUsedWithAnotherAmount() {
        UUID applicationId = insertApplication();
        useCase.confirm(command(applicationId));

        assertThatThrownBy(() -> useCase.confirm(
                command(applicationId, IDEMPOTENCY_KEY, APPROVED_AMOUNT + 1)))
                .isInstanceOf(IdempotencyPayloadConflictException.class);

        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(count("idempotency_record")).isEqualTo(1);
        assertThat(count("security_audit_event")).isZero();
    }

    @Test
    void confirm_ShouldAcceptBothCustomers_WhenTheySendTheSameKeyForTheirOwnApplications() {
        UUID applicationA = insertApplication();
        UUID applicationB = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(
                jdbcTemplate, applicationB, "customer-user-002", "CIF000002");

        ConfirmDisbursementResult resultA = useCase.confirm(command(applicationA));
        ConfirmDisbursementResult resultB = useCase.confirm(commandFor(
                applicationB, "customer-user-002", "CIF000002", IDEMPOTENCY_KEY, APPROVED_AMOUNT));

        assertThat(resultA.replayed()).isFalse();
        assertThat(resultB.replayed()).isFalse();
        assertThat(resultB.acceptance().disbursementTransactionId())
                .isNotEqualTo(resultA.acceptance().disbursementTransactionId());
        assertThat(count("idempotency_record")).isEqualTo(2);
    }

    @Test
    void confirm_ShouldKeepNoKey_WhenContractIsNotSignedAndSucceedAfterSigning() {
        UUID applicationId = insertApplication();
        jdbcTemplate.update("""
                UPDATE loan_application
                SET contract_signed = FALSE, contract_version = NULL, contract_signed_at = NULL
                WHERE id = ?
                """, applicationId);

        assertThatThrownBy(() -> useCase.confirm(command(applicationId)))
                .isInstanceOf(ApplicationStateConflictException.class);

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT event_type, reason_code FROM security_audit_event");
        assertThat(audit.get("event_type")).isEqualTo("APPLICATION_STATE_GUARD_REJECTED");
        assertThat(audit.get("reason_code")).isEqualTo("CONTRACT_NOT_SIGNED");
        assertThat(count("idempotency_record")).isZero();
        assertThat(count("disbursement_transaction")).isZero();

        jdbcTemplate.update("""
                UPDATE loan_application
                SET contract_signed = TRUE, contract_version = '1.0', contract_signed_at = submitted_at
                WHERE id = ?
                """, applicationId);

        ConfirmDisbursementResult retry = useCase.confirm(command(applicationId));

        assertThat(retry.replayed()).isFalse();
        assertThat(count("disbursement_transaction")).isEqualTo(1);
    }

    @Test
    void confirm_ShouldConflictWithoutKeyOrAudit_WhenApplicationAlreadyHasTicket() {
        UUID applicationId = insertApplication();
        ticketStore.insert(ticketFactory.create(applicationId, UUID.randomUUID(), NOW));

        assertThatThrownBy(() -> useCase.confirm(command(applicationId)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(count("idempotency_record")).isZero();
        assertThat(count("security_audit_event")).isZero();
        assertThat(applicationStatus(applicationId)).isEqualTo("APPROVED");
        assertThat(applicationVersion(applicationId)).isZero();
    }

    @Test
    void confirm_ShouldWriteNothing_WhenApplicationDoesNotExist() {
        assertThatThrownBy(() -> useCase.confirm(command(UUID.randomUUID())))
                .isInstanceOf(LoanApplicationNotFoundException.class);

        assertThat(count("security_audit_event")).isZero();
        assertThat(count("idempotency_record")).isZero();
        assertThat(count("disbursement_transaction")).isZero();
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private String applicationStatus(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                applicationId);
    }

    private long applicationVersion(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT version FROM loan_application WHERE id = ?", Long.class, applicationId);
    }

    private String ticketStatus(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT execution_status FROM disbursement_transaction WHERE loan_application_id = ?",
                String.class,
                applicationId);
    }

    private UUID feeOperationId(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT fee_operation_id FROM disbursement_transaction WHERE loan_application_id = ?",
                UUID.class,
                applicationId);
    }
}
