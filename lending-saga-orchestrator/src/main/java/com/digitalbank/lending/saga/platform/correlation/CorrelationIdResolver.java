package com.digitalbank.lending.saga.platform.correlation;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resolves the correlation ID for a request.
 *
 * <p>If the incoming value is a canonical UUID v4, this class uses it.
 * If the value is missing, blank, invalid, or not UUID v4, this class
 * creates a new UUID v4 value.
 *
 * <p>The resolver is used by the correlation filter before the value is
 * stored in {@link CorrelationContext}, MDC, and the HTTP response header.
 */
@Component
public class CorrelationIdResolver {

    /**
     * Resolves the correlation ID from an incoming value.
     *
     * <p>A valid canonical UUID v4 value is reused. Any other value is
     * ignored and replaced with a new UUID v4 value.
     *
     * @param candidate the incoming correlation ID value
     * @return the resolved correlation ID
     */
    public String resolve(String candidate) {
        if (isCanonicalUuidV4(candidate)) {
            return UUID.fromString(candidate).toString();
        }

        return UUID.randomUUID().toString();
    }

    /**
     * Checks if a value is a canonical UUID v4 string.
     *
     * <p>Canonical means the value must be equal to the normal UUID string
     * format returned by {@link UUID#toString()}.
     *
     * @param candidate the value to check
     * @return {@code true} when the value is a canonical UUID v4 string
     */
    public boolean isCanonicalUuidV4(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }

        try {
            UUID uuid = UUID.fromString(candidate);
            return uuid.version() == 4 && uuid.toString().equals(candidate);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}