package com.digitalbank.lending.saga.platform.time;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the shared UTC {@link Clock}. Use it instead of system time. Tests can replace it with a
 * fixed clock.
 *
 * <p>The clock ticks in whole microseconds. PostgreSQL stores timestamps with microsecond
 * precision and rounds extra digits, while the JVM clock on Linux has nanosecond precision. A
 * nanosecond value can come back from the database a little later than it was saved, so a later
 * check such as {@code completedAt.isBefore(createdAt)} fails. Ticking in microseconds keeps every
 * saved time equal to the value read back.</p>
 */
@Configuration
class SagaTimeConfiguration {

    @Bean
    Clock sagaClock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}