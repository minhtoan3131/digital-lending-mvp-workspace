package com.digitalbank.lending.saga.disbursement.application.service;

import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CUSTOMER_SUBJECT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CORRELATION_ID;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Proves that the four writes of a confirmation roll back together.
 *
 * <p>The tests run outside a test transaction, so the database shows the real final result.</p>
 */
class ConfirmDisbursementRollbackIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Autowired
    private ConfirmDisbursementUseCase useCase;

    @Autowired
    private ConfirmDisbursementTransaction transaction;

    @Autowired
    private DisbursementTransactionFactory ticketFactory;

    @MockitoSpyBean
    private DisbursementAcceptanceSnapshotCodec snapshotCodec;

    @Test
    void execute_ShouldRollbackEverything_WhenApplicationVersionIsStale() {
        UUID applicationId = insertApplication();
        DisbursementTransaction ticket = ticketFactory.create(applicationId, CORRELATION_ID, NOW);
        LogicalIdempotencyKey logicalKey = new LogicalIdempotencyKey(
                CUSTOMER_SUBJECT, IdempotencyOperationType.CONFIRM_DISBURSEMENT, IDEMPOTENCY_KEY);
        ConfirmDisbursementFingerprint fingerprint =
                ConfirmDisbursementFingerprint.from(command(applicationId));
        long staleVersion = 99;

        assertThatThrownBy(() -> transaction.execute(
                logicalKey, fingerprint, staleVersion, ticket, NOW))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);

        assertNoConfirmationState(applicationId);
    }

    @Test
    void confirm_ShouldRollbackEverythingAndAllowRetry_WhenSnapshotEncodingFails() {
        UUID applicationId = insertApplication();
        willThrow(new IllegalStateException("Snapshot test failure"))
                .willCallRealMethod()
                .given(snapshotCodec)
                .toCompletion(any());

        assertThatThrownBy(() -> useCase.confirm(command(applicationId)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Snapshot test failure");
        assertNoConfirmationState(applicationId);

        ConfirmDisbursementResult retry = useCase.confirm(command(applicationId));

        assertThat(retry.replayed()).isFalse();
        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(count("idempotency_record")).isEqualTo(1);
    }

    private void assertNoConfirmationState(UUID applicationId) {
        String status = jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                applicationId);
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM loan_application WHERE id = ?", Long.class, applicationId);
        assertThat(status).isEqualTo("APPROVED");
        assertThat(version).isZero();
        assertThat(count("disbursement_transaction")).isZero();
        assertThat(count("idempotency_record")).isZero();
        assertThat(count("security_audit_event")).isZero();
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
