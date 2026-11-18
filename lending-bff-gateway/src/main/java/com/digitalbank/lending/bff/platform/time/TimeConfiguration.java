package com.digitalbank.lending.bff.platform.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides one shared UTC {@link Clock}, so time is the same in local runs, tests and logs.
 */

@Configuration
class TimeConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}