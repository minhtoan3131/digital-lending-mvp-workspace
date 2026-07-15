package com.digitalbank.lending.bff.dashboard.adapter.out;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timeout settings for Dashboard provider calls.
 *
 * <p>Missing values use a two-second default. Configured values must be
 * positive.
 *
 * @param connectTimeout the maximum time allowed to establish a connection
 * @param readTimeout the maximum time allowed to read a provider response
 */
@ConfigurationProperties(prefix = "digital-lending.bff.dashboard-provider")
public record DashboardProviderProperties(
        Duration connectTimeout,
        Duration readTimeout
) {
    /**
     * Applies defaults and validates the timeout settings.
     *
     * @throws IllegalArgumentException if a timeout is zero or negative
     */
    public DashboardProviderProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(2) : readTimeout;

        if (connectTimeout.isZero() || connectTimeout.isNegative()) {
            throw new IllegalArgumentException("connectTimeout must be positive");
        }
        if (readTimeout.isZero() || readTimeout.isNegative()) {
            throw new IllegalArgumentException("readTimeout must be positive");
        }
    }
}
