package com.digitalbank.lending.simulator.platform.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides time for the Simulator app.
 */
@Configuration
class SimulatorTimeConfiguration {

    @Bean
    Clock simulatorClock() {
        return Clock.systemUTC();
    }
}
