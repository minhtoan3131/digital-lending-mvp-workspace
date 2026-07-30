package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configures timeout limits for Saga loan application submission calls.
 *
 * <p>Timeouts are explicit so one slow internal call cannot keep a public
 * request open without a known bound. Both values must be positive.</p>
 *
 * @param connectTimeout maximum time allowed to establish the connection
 * @param readTimeout maximum time allowed to wait for the Saga response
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

