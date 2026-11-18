package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timeouts for Saga submission calls. They are explicit so a slow internal call cannot keep a
 * public
 * request open without a limit. Both values must be positive.
 */
@ConfigurationProperties(prefix = "digital-lending.bff.saga-submission")
public record SagaSubmissionProperties(
        Duration connectTimeout,
        Duration readTimeout) {

    public SagaSubmissionProperties {
        connectTimeout = connectTimeout == null
                ? Duration.ofSeconds(2)
                : connectTimeout;
        readTimeout = readTimeout == null
                ? Duration.ofSeconds(5)
                : readTimeout;

        if (connectTimeout.isZero() || connectTimeout.isNegative()) {
            throw new IllegalArgumentException(
                    "connectTimeout must be positive"
            );
        }
        if (readTimeout.isZero() || readTimeout.isNegative()) {
            throw new IllegalArgumentException(
                    "readTimeout must be positive"
            );
        }
    }
}

