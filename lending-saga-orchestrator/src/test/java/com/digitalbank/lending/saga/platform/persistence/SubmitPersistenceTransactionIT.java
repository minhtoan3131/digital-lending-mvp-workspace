package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves that the persistence stores join the transaction of the use case.
 *
 * <p>The probe writes through both stores and then fails on purpose. Seeing
 * zero rows afterward proves that the application, document references, and
 * idempotency record share one outer transaction.</p>
 */
@Import(SubmitPersistenceTransactionIT.TransactionTestConfiguration.class)
class SubmitPersistenceTransactionIT extends AbstractSagaSpringBootIT {

    private static final Instant NOW = Instant.parse("2026-07-26T00:00:00Z");
    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String DOCUMENT_ID =
            "DMS-OBJ-7c090f3c3fea4b58";
    private static final String REQUEST_HASH =
            "dd7e85c3537d64165da8462e7736e2c1"
                    + "118599a92ae602645332ba8b66a3fa5d";

    @Autowired
    private TransactionProbe transactionProbe;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Test
    void insertAndFail_ShouldRollbackAllState_WhenOuterTransactionFails() {
        assertThatThrownBy(transactionProbe::insertAndFail)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Submit transaction probe failure");

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class
        )).isZero();
    }

    @TestConfiguration
    static class TransactionTestConfiguration {

        @Bean
        TransactionProbe transactionProbe(
                LoanApplicationStore loanApplicationStore,
                IdempotencyRecordStore idempotencyRecordStore
        ) {
            return new TransactionProbe(
                    loanApplicationStore,
                    idempotencyRecordStore
            );
        }
    }

    static class TransactionProbe {

        private final LoanApplicationStore loanApplicationStore;
        private final IdempotencyRecordStore idempotencyRecordStore;

        TransactionProbe(
                LoanApplicationStore loanApplicationStore,
                IdempotencyRecordStore idempotencyRecordStore
        ) {
            this.loanApplicationStore = loanApplicationStore;
            this.idempotencyRecordStore = idempotencyRecordStore;
        }

        @Transactional
        public void insertAndFail() {
            idempotencyRecordStore.insertProcessing(
                    new NewIdempotencyRecord(
                            new LogicalIdempotencyKey(
                                    "customer-user-001",
                                    IdempotencyOperationType.SUBMIT_APPLICATION,
                                    IDEMPOTENCY_KEY
                            ),
                            REQUEST_HASH,
                            1,
                            NOW,
                            null
                    )
            );
            loanApplicationStore.insert(application());

            // Fail after every write. Spring must roll back the whole outer
            // transaction, including writes flushed by both store adapters.
            throw new IllegalStateException("Submit transaction probe failure");
        }

        private static LoanApplicationData application() {
            return new LoanApplicationData(
                    APPLICATION_ID,
                    "customer-user-001",
                    "CIF000001",
                    "CONSUMER_CASH_LOAN_V1",
                    50_000_000L,
                    null,
                    "VND",
                    24,
                    "Chi tiêu cá nhân",
                    "ACC-000001",
                    LoanApplicationStatus.PENDING_EVALUATION,
                    false,
                    null,
                    null,
                    NOW,
                    0,
                    NOW,
                    NOW,
                    List.of(
                            new LoanDocumentReferenceData(
                                    DOCUMENT_ID,
                                    LoanDocumentType.INCOME_PROOF,
                                    NOW
                            )
                    )
            );
        }
    }
}
