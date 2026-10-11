package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sets independent connection and read limits for application queries.
 *
 * <p>Defaults allow two seconds to connect and two seconds to wait for data.
 * Each value must represent at least one millisecond.</p>
 */
@ConfigurationProperties(prefix = "digital-lending.bff.saga-loan-application-query")
public record SagaLoanApplicationQueryProperties(Duration connectTimeout, Duration readTimeout) {

    public SagaLoanApplicationQueryProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(2) : readTimeout;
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
