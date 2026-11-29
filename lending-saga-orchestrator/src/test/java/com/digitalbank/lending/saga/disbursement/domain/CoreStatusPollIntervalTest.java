package com.digitalbank.lending.saga.disbursement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CoreStatusPollIntervalTest {

    @Test
    void nextAttemptAt_ShouldAddInterval_WhenIntervalIsPositive() {
        Instant now = Instant.parse("2026-11-20T10:00:00Z");
        CoreStatusPollInterval interval = new CoreStatusPollInterval(Duration.ofSeconds(5));

        assertThat(interval.nextAttemptAt(now)).isEqualTo(now.plusSeconds(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S"})
    void constructor_ShouldRejectValue_WhenIntervalIsNotPositive(String value) {
        Duration bad = Duration.parse(value);

        assertThatThrownBy(() -> new CoreStatusPollInterval(bad))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectValue_WhenIntervalIsMissing() {
        assertThatThrownBy(() -> new CoreStatusPollInterval(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
