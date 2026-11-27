package com.digitalbank.lending.saga.disbursement.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the four values of a transfer order and keeps the account and the amount out of the
 * text form.
 */
class CoreDisbursementRequestTest {

    private static final UUID CORE_TRACE_NO =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Test
    void constructor_ShouldKeepValues_WhenAllValuesAreValid() {
        CoreDisbursementRequest request =
                new CoreDisbursementRequest(CORE_TRACE_NO, "ACC-000001", 50_000_000L, CORRELATION_ID);

        assertThat(request.coreTraceNo()).isEqualTo(CORE_TRACE_NO);
        assertThat(request.settlementAccountId()).isEqualTo("ACC-000001");
        assertThat(request.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(request.correlationId()).isEqualTo(CORRELATION_ID);
    }

    @Test
    void constructor_ShouldReject_WhenAnIdIsNull() {
        assertThatThrownBy(
                () -> new CoreDisbursementRequest(null, "ACC-000001", 1L, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                () -> new CoreDisbursementRequest(CORE_TRACE_NO, "ACC-000001", 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void constructor_ShouldReject_WhenAccountIsBlank(String account) {
        assertThatThrownBy(
                () -> new CoreDisbursementRequest(CORE_TRACE_NO, account, 1L, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldReject_WhenAccountIsMissingOrTooLong() {
        assertThatThrownBy(
                () -> new CoreDisbursementRequest(CORE_TRACE_NO, null, 1L, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CoreDisbursementRequest(
                CORE_TRACE_NO, "A".repeat(65), 1L, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    void constructor_ShouldReject_WhenAmountIsNotPositive(long amount) {
        assertThatThrownBy(() -> new CoreDisbursementRequest(
                CORE_TRACE_NO, "ACC-000001", amount, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toString_ShouldNotShowAccountOrAmount_WhenRequestIsPrinted() {
        CoreDisbursementRequest request =
                new CoreDisbursementRequest(CORE_TRACE_NO, "ACC-000001", 50_000_000L, CORRELATION_ID);

        assertThat(request.toString())
                .contains(CORE_TRACE_NO.toString())
                .doesNotContain("ACC-000001")
                .doesNotContain("50000000");
    }
}
