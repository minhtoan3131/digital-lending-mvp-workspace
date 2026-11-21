package com.digitalbank.lending.saga.disbursement.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DisbursementFeeTest {

    @Test
    void constructor_ShouldAcceptFee_WhenAmountIsPositiveAndCurrencyIsVnd() {
        assertThatCode(() -> new DisbursementFee(100_000L, "VND"))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void constructor_ShouldRejectFee_WhenAmountIsNotPositive(long amount) {
        assertThatThrownBy(() -> new DisbursementFee(amount, "VND"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be greater than zero");
    }

    @ParameterizedTest
    @ValueSource(strings = {"USD", "vnd", ""})
    void constructor_ShouldRejectFee_WhenCurrencyIsNotVnd(String currency) {
        assertThatThrownBy(() -> new DisbursementFee(100_000L, currency))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("currency must be VND");
    }

    @Test
    void constructor_ShouldRejectFee_WhenCurrencyIsNull() {
        assertThatThrownBy(() -> new DisbursementFee(100_000L, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("currency must be VND");
    }
}
