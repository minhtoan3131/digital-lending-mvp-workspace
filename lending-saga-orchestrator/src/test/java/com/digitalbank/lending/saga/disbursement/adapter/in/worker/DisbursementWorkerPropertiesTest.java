package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the startup limits of the core status poll interval and the operator review deadline.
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

    @Test
    void constructor_ShouldAcceptValue_WhenOperatorReviewAfterIsAtMaximum() {
        DisbursementWorkerProperties properties =
                properties(Duration.ofSeconds(5), Duration.ofDays(7));

        assertThat(properties.operatorReviewAfter()).isEqualTo(Duration.ofDays(7));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S", "P7DT0.001S"})
    void constructor_ShouldFail_WhenOperatorReviewAfterIsOutOfRange(String value) {
        Duration bad = Duration.parse(value);

        assertThatThrownBy(() -> properties(Duration.ofSeconds(5), bad))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("operator-review-after");
    }

    @Test
    void constructor_ShouldFail_WhenOperatorReviewAfterIsMissing() {
        assertThatThrownBy(() -> properties(Duration.ofSeconds(5), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("operator-review-after");
    }

    /**
     * A deadline that is not longer than the lease or the check interval could stop a ticket
     * before it gets one more automatic try.
     */
    @ParameterizedTest
    @ValueSource(strings = {"PT15S", "PT1M"})
    void constructor_ShouldFail_WhenOperatorReviewAfterLeavesNoRetry(String value) {
        Duration deadline = Duration.parse(value);

        assertThatThrownBy(() -> properties(Duration.ofMinutes(1), deadline))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("disbursement-worker.operator-review-after must be longer than "
                        + "lease-duration and core-status-poll-interval");
    }

    private static DisbursementWorkerProperties properties(Duration coreStatusPollInterval) {
        return properties(coreStatusPollInterval, Duration.ofMinutes(30));
    }

    private static DisbursementWorkerProperties properties(
            Duration coreStatusPollInterval, Duration operatorReviewAfter) {
        return new DisbursementWorkerProperties(
                true,
                "properties-test-worker",
                Duration.ofMillis(500),
                10,
                Duration.ofSeconds(15),
                Duration.ofSeconds(1),
                coreStatusPollInterval,
                operatorReviewAfter);
    }
}
