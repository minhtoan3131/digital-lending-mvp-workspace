package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the startup limits of the core status poll interval.
 */
class DisbursementWorkerPropertiesTest {

    @Test
    void constructor_ShouldAcceptValue_WhenCoreStatusPollIntervalIsAtMaximum() {
        DisbursementWorkerProperties properties = properties(Duration.ofMinutes(5));

        assertThat(properties.coreStatusPollInterval()).isEqualTo(Duration.ofMinutes(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S", "PT5M0.001S"})
    void constructor_ShouldFail_WhenCoreStatusPollIntervalIsOutOfRange(String value) {
        Duration bad = Duration.parse(value);

        assertThatThrownBy(() -> properties(bad))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("core-status-poll-interval");
    }

    @Test
    void constructor_ShouldFail_WhenCoreStatusPollIntervalIsMissing() {
        assertThatThrownBy(() -> properties(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("core-status-poll-interval");
    }

    private static DisbursementWorkerProperties properties(Duration coreStatusPollInterval) {
        return new DisbursementWorkerProperties(
                true,
                "properties-test-worker",
                Duration.ofMillis(500),
                10,
                Duration.ofSeconds(15),
                Duration.ofSeconds(1),
                coreStatusPollInterval);
    }
}
