package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sets the connect and read limits for disbursement confirmation. The defaults are two seconds
 * and five seconds. A timeout never allows a second request.
 */
@ConfigurationProperties(prefix = "digital-lending.bff.saga-disbursement-confirmation")
public record SagaDisbursementConfirmationProperties(
        Duration connectTimeout,
        Duration readTimeout) {

    public SagaDisbursementConfirmationProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(5) : readTimeout;
        requirePositiveMillis(connectTimeout, "connectTimeout");
        requirePositiveMillis(readTimeout, "readTimeout");
    }

    private static void requirePositiveMillis(Duration value, String field) {
        try {
            if (value.toMillis() < 1) {
                throw new IllegalArgumentException(field + " must be at least one millisecond");
            }
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(field + " is too large");
        }
    }
}
