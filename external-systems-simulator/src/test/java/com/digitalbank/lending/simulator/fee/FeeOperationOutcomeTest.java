package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeeOperationOutcomeTest {

    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID APPLICATION_REFERENCE =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Test
    void constructor_ShouldCreateOutcome_WhenValuesAreValid() {
        FeeOperationOutcome outcome = FeeOperationOutcomeTestData.collected(FEE_OPERATION_ID);

        assertThat(outcome.outcome()).isEqualTo(FeeOperationOutcome.Outcome.COLLECTED);
        assertThat(outcome.transactionReference())
                .isEqualTo(FeeOperationOutcomeTestData.TRANSACTION_REFERENCE);
    }

    @Test
    void constructor_ShouldRejectOutcome_WhenCollectedWithoutTransactionReference() {
        assertThatThrownBy(() -> outcome(FeeOperationOutcome.Outcome.COLLECTED, null, 100_000, "VND"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectOutcome_WhenCollectedWithTooLongTransactionReference() {
        String tooLong = "x".repeat(FeeOperationOutcome.MAX_TRANSACTION_REFERENCE_LENGTH + 1);

        assertThatThrownBy(() -> outcome(FeeOperationOutcome.Outcome.COLLECTED, tooLong, 100_000, "VND"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectOutcome_WhenDeclinedHasTransactionReference() {
        assertThatThrownBy(() -> outcome(FeeOperationOutcome.Outcome.DECLINED, "REF-1", 100_000, "VND"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectOutcome_WhenFeeAmountIsNotPositive() {
        assertThatThrownBy(() -> outcome(FeeOperationOutcome.Outcome.DECLINED, null, 0, "VND"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectOutcome_WhenCurrencyIsNotVnd() {
        assertThatThrownBy(() -> outcome(FeeOperationOutcome.Outcome.DECLINED, null, 100_000, "USD"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static FeeOperationOutcome outcome(
            FeeOperationOutcome.Outcome outcome,
            String transactionReference,
            long feeAmount,
            String currency
    ) {
        return new FeeOperationOutcome(
                FEE_OPERATION_ID,
                APPLICATION_REFERENCE,
                outcome,
                transactionReference,
                feeAmount,
                currency,
                FeeOperationOutcomeTestData.RECORDED_AT
        );
    }
}
