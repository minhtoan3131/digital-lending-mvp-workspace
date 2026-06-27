package com.digitalbank.lending.bff.platform.correlation;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

/**
 * Resolves the correlation ID from the current HTTP request.
 *
 * <p>This class reads the correlation ID from the request attribute.
 * The attribute is normally set by {@link CorrelationIdFilter}.
 *
 * <p>If the attribute is missing, this class creates a new UUID as a
 * safe fallback.
 *
 * <p>This class has only static helper methods. It has no state and must
 * not be created as an object.
 */

public final class CorrelationIdResolver {

    private CorrelationIdResolver() {
    }

    public static String from(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        return UUID.randomUUID().toString();
    }
}