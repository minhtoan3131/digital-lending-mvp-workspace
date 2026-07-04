package com.digitalbank.lending.simulator.testsupport;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Provides a fixed clock for Simulator integration tests.
 *
 * <p>The fixed clock makes timestamp assertions stable and repeatable.
 */
@TestConfiguration
public class SimulatorFixedClockTestConfiguration {

    public static final Instant FIXED_NOW = Instant.parse("2026-07-04T00:00:00Z");

    /**
     * Provides a fixed clock for tests.
     *
     * @return the fixed test clock
     */
    @Bean
    @Primary
    Clock fixedClock() {
        return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    }
}