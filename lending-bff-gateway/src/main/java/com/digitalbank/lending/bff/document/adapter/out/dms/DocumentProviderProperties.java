package com.digitalbank.lending.bff.document.adapter.out.dms;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configures timeout limits for DMS document upload calls.
 *
 * <p>The default connection timeout is two seconds and the default read
 * timeout is ten seconds. Both values must be positive.</p>
 *
 * @param connectTimeout maximum time allowed to establish the connection
 * @param readTimeout maximum time allowed to wait for the DMS response
 * @throws IllegalArgumentException when either configured timeout is zero or negative
 */
@ConfigurationProperties(prefix = "digital-lending.bff.document-provider")
public record DocumentProviderProperties(
        Duration connectTimeout,
        Duration readTimeout
) {

    public DocumentProviderProperties {
        connectTimeout = connectTimeout == null
                ? Duration.ofSeconds(2)
                : connectTimeout;
        readTimeout = readTimeout == null
                ? Duration.ofSeconds(10)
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
