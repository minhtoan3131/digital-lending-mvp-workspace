package com.digitalbank.lending.saga.platform.correlation;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resolves the correlation ID for a request.
 *
 * <p>It reuses a canonical UUID v4. A missing, blank or invalid value is replaced with a new UUID
 * v4.</p>
 */
@Component
public class CorrelationIdResolver {

    public String resolve(String candidate) {
        if (isCanonicalUuidV4(candidate)) {
            return UUID.fromString(candidate).toString();
        }

        return UUID.randomUUID().toString();
    }

    /**
     * Canonical means equal to the string returned by {@link UUID#toString()}.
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