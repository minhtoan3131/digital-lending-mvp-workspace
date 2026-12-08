package com.digitalbank.lending.bff.platform.time;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides one shared UTC {@link Clock}, so time is the same in local runs, tests and logs.
 *
 * <p>The clock ticks in whole microseconds, like the Saga and Simulator clocks. The BFF has no
 * database, but times it sends then have the same precision as the times the other apps store.</p>
 */

@Configuration
class TimeConfiguration {

    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}