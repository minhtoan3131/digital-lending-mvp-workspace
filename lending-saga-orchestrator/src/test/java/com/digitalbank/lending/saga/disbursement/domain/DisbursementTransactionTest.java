package com.digitalbank.lending.saga.disbursement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the rules of a new disbursement transaction.
 */
class DisbursementTransactionTest {

    private static final UUID TRANSACTION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID APPLICATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    @Test
    void initial_ShouldStartInInitWithVersionZero_WhenValuesAreValid() {
        DisbursementTransaction transaction = DisbursementTransaction.initial(
                TRANSACTION_ID, APPLICATION_ID, FEE_OPERATION_ID, CORRELATION_ID, NOW);

        assertThat(transaction.executionStatus()).isEqualTo(DisbursementExecutionStatus.INIT);
        assertThat(transaction.version()).isZero();
        assertThat(transaction.createdAt()).isEqualTo(NOW);
        assertThat(transaction.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void initial_ShouldRejectValue_WhenFeeOperationIdIsNotUuidV4() {
        UUID notV4 = UUID.fromString("33333333-3333-1333-8333-333333333333");

        assertThatThrownBy(() -> DisbursementTransaction.initial(
                TRANSACTION_ID, APPLICATION_ID, notV4, CORRELATION_ID, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeOperationId must be a UUID v4");
    }

    @Test
    void constructor_ShouldRejectValue_WhenUpdatedAtIsBeforeCreatedAt() {
        assertThatThrownBy(() -> new DisbursementTransaction(
                TRANSACTION_ID,
                APPLICATION_ID,
                DisbursementExecutionStatus.INIT,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                0,
                NOW,
                NOW.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("updatedAt must not be before createdAt");
    }
}
