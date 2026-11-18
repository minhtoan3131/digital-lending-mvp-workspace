package com.digitalbank.lending.saga.platform.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the shared UTC {@link Clock}. Use it instead of system time. Tests can replace it with a
 * fixed clock.
 */
@Configuration
class SagaTimeConfiguration {

    @Bean
    Clock sagaClock() {
        return Clock.systemUTC();
    }
}