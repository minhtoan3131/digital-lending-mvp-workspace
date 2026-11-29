package com.digitalbank.lending.simulator.platform.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class SimulatorCorePropertiesTest {

    @Test
    void create_ShouldKeepDelay_WhenDelayIsPositive() {
        SimulatorCoreProperties properties = new SimulatorCoreProperties(Duration.ofMillis(1));

        assertThat(properties.unknownOutcomeDelay()).isEqualTo(Duration.ofMillis(1));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"PT0S", "PT-1S"})
    void create_ShouldRejectDelay_WhenDelayIsNotPositive(Duration delay) {
        assertThatThrownBy(() -> new SimulatorCoreProperties(delay))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("unknownOutcomeDelay must be positive");
    }
}
