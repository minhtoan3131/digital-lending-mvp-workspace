package com.digitalbank.lending.saga.platform.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the shared clock for the Saga service.
 *
 * <p>Application code should use this {@link Clock} bean instead of calling
 * system time directly.
 *
 * <p>The production clock uses UTC time. This keeps timestamps stable across
 * local run, tests, database records, and logs.
 *
 * <p>Tests can replace this bean with a fixed clock when they need stable
 * time values.
 */
@Configuration
class SagaTimeConfiguration {

    /**
     * Creates the production clock for Saga.
     *
     * @return a UTC system clock
     */
    @Bean
    Clock sagaClock() {
        return Clock.systemUTC();
    }
}