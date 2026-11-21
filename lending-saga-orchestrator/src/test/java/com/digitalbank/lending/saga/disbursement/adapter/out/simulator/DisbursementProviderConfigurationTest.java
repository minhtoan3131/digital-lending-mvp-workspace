package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the startup rules for the fee value and the fee call deadline. A bad value must stop
 * the application from starting.
 */
class DisbursementProviderConfigurationTest {

    private final DisbursementProviderConfiguration configuration =
            new DisbursementProviderConfiguration();

    @Test
    void disbursementFee_ShouldKeepAmountAndCurrency_WhenValuesAreValid() {
        DisbursementFee fee =
                configuration.disbursementFee(new DisbursementFeeProperties(100_000L, "VND"));

        assertThat(fee).isEqualTo(new DisbursementFee(100_000L, "VND"));
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    void disbursementFee_ShouldFail_WhenAmountIsNotPositive(long amount) {
        assertThatThrownBy(() -> configuration.disbursementFee(
                new DisbursementFeeProperties(amount, "VND")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void disbursementFee_ShouldFail_WhenCurrencyIsNotVnd() {
        assertThatThrownBy(() -> configuration.disbursementFee(
                new DisbursementFeeProperties(100_000L, "USD")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void providerProperties_ShouldAcceptDeadline_WhenDeadlineIsPositiveAndBounded() {
        assertThat(new DisbursementProviderProperties(Duration.ofSeconds(2)).grpcDeadline())
                .isEqualTo(Duration.ofSeconds(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S", "PT31S"})
    void providerProperties_ShouldFail_WhenDeadlineIsNotPositiveOrTooLong(String deadline) {
        assertThatThrownBy(() -> new DisbursementProviderProperties(Duration.parse(deadline)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void providerProperties_ShouldFail_WhenDeadlineIsMissing() {
        assertThatThrownBy(() -> new DisbursementProviderProperties(null))
                .isInstanceOf(IllegalStateException.class);
    }
}
