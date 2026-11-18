package com.digitalbank.lending.bff.dashboard.adapter.out;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timeouts for Dashboard provider calls. A missing value uses two seconds. A value must be
 * positive.
 */
@ConfigurationProperties(prefix = "digital-lending.bff.dashboard-provider")
public record DashboardProviderProperties(
        Duration connectTimeout,
        Duration readTimeout
) {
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
