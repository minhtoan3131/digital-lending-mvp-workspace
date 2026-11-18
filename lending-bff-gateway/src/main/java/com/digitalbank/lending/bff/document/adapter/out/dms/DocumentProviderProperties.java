package com.digitalbank.lending.bff.document.adapter.out.dms;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Timeouts for DMS upload calls. The defaults are two seconds to connect and ten seconds to read. A
 * value must be positive.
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
