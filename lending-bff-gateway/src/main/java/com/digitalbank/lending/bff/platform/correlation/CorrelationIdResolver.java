package com.digitalbank.lending.bff.platform.correlation;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

/**
 * Reads the correlation ID from the request attribute set by {@link CorrelationIdFilter}.
 * If the attribute is missing, it creates a new UUID as a fallback. Static helpers only.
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