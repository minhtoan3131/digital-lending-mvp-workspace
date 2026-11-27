package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the startup rules for the fee value and the provider call limits.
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
    void providerProperties_ShouldKeepTimeouts_WhenValuesArePositiveAndBounded() {
        DisbursementProviderProperties properties = new DisbursementProviderProperties(
                Duration.ofSeconds(2),
                Duration.ofMillis(500),
                Duration.ofSeconds(3));

        assertThat(properties.grpcDeadline()).isEqualTo(Duration.ofSeconds(2));
        assertThat(properties.restConnectTimeout()).isEqualTo(Duration.ofMillis(500));
        assertThat(properties.restResponseTimeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S", "PT31S"})
    void providerProperties_ShouldFail_WhenATimeoutIsNotPositiveOrTooLong(String value) {
        Duration bad = Duration.parse(value);
        Duration good = Duration.ofSeconds(2);

        assertThatThrownBy(() -> new DisbursementProviderProperties(bad, good, good))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("grpc-deadline");
        assertThatThrownBy(() -> new DisbursementProviderProperties(good, bad, good))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rest-connect-timeout");
        assertThatThrownBy(() -> new DisbursementProviderProperties(good, good, bad))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rest-response-timeout");
    }

    @Test
    void providerProperties_ShouldFail_WhenATimeoutIsMissing() {
        Duration good = Duration.ofSeconds(2);

        assertThatThrownBy(() -> new DisbursementProviderProperties(null, good, good))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new DisbursementProviderProperties(good, null, good))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new DisbursementProviderProperties(good, good, null))
                .isInstanceOf(IllegalStateException.class);
    }
}
