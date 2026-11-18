package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Verifies storing disbursement transactions and the "one per application" rule.
 */
class JpaDisbursementTransactionStoreAdapterIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Test
    void insert_ShouldStoreInitTransaction_WhenApplicationHasNone() {
        UUID applicationId = insertApplication();
        DisbursementTransaction transaction = factory.create(applicationId, UUID.randomUUID(), NOW);

        DisbursementTransaction stored = store.insert(transaction);

        assertThat(stored).isEqualTo(transaction);
        String status = jdbcTemplate.queryForObject(
                "SELECT execution_status FROM disbursement_transaction WHERE loan_application_id = ?",
                String.class,
                applicationId);
        assertThat(status).isEqualTo("INIT");
    }

    @Test
    void insert_ShouldThrowDuplicate_WhenApplicationAlreadyHasTransaction() {
        UUID applicationId = insertApplication();
        store.insert(factory.create(applicationId, UUID.randomUUID(), NOW));
        DisbursementTransaction second = factory.create(applicationId, UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> store.insert(second))
                .isInstanceOf(DuplicateDisbursementTransactionException.class);
        assertThat(countTransactions()).isEqualTo(1);
    }

    @Test
    void insert_ShouldKeepOriginalError_WhenFeeOperationIdIsUsedTwice() {
        UUID firstApplicationId = insertApplication();
        DisbursementTransaction first = factory.create(firstApplicationId, UUID.randomUUID(), NOW);
        store.insert(first);
        DisbursementTransaction sameFeeId = DisbursementTransaction.initial(
                UUID.randomUUID(),
                insertApplication(),
                first.feeOperationId(),
                UUID.randomUUID(),
                NOW);

        assertThatThrownBy(() -> store.insert(sameFeeId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_ShouldKeepOriginalError_WhenApplicationDoesNotExist() {
        DisbursementTransaction transaction = factory.create(UUID.randomUUID(), UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> store.insert(transaction))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(countTransactions()).isZero();
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private Integer countTransactions() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM disbursement_transaction", Integer.class);
    }
}
