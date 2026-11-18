package com.digitalbank.lending.saga.disbursement.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the first state made by the factory.
 */
class DisbursementTransactionFactoryTest {

    private static final UUID TRANSACTION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID APPLICATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Test
    void create_ShouldMakeInitTransactionWithOwnFeeOperationId_WhenInputIsValid() {
        Iterator<UUID> ids = List.of(TRANSACTION_ID, FEE_OPERATION_ID).iterator();
        IdGenerator idGenerator = ids::next;
        DisbursementTransactionFactory factory = new DisbursementTransactionFactory(idGenerator);

        DisbursementTransaction transaction = factory.create(APPLICATION_ID, CORRELATION_ID, NOW);

        assertThat(transaction.disbursementTransactionId()).isEqualTo(TRANSACTION_ID);
        assertThat(transaction.feeOperationId()).isEqualTo(FEE_OPERATION_ID);
        assertThat(transaction.feeOperationId()).isNotEqualTo(transaction.disbursementTransactionId());
        assertThat(transaction.feeOperationId()).isNotEqualTo(CORRELATION_ID);
        assertThat(transaction.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(transaction.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(transaction.executionStatus()).isEqualTo(DisbursementExecutionStatus.INIT);
        assertThat(transaction.createdAt()).isEqualTo(NOW);
    }
}
