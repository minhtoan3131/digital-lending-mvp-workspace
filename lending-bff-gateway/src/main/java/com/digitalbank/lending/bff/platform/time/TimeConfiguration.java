package com.digitalbank.lending.bff.platform.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creates time objects for the BFF service.
 *
 * <p>This class provides one shared {@link Clock} bean.
 * Application code can use this clock to get the current time.
 *
 * <p>The clock uses UTC time. This keeps time values clear and stable
 * between local run, tests, logs, and later service calls.
 */

@Configuration
class TimeConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}