package com.digitalbank.lending.bff.foundation.context;

import java.time.Instant;

/**
 * Common data for one customer request: correlation ID, request time and checked customer identity.
 * All fields are required. The time is the time when the context is created.
 */

public record RequestContext(
        String correlationId,
        Instant requestTime,
        CustomerIdentity customerIdentity
) {
    public RequestContext {
        if (correlationId == null || correlationId.isBlank()) {
            throw new IllegalArgumentException("correlationId must not be blank");
        }
        if (requestTime == null) {
            throw new IllegalArgumentException("requestTime must not be null");
        }
        if (customerIdentity == null) {
            throw new IllegalArgumentException("customerIdentity must not be null");
        }
    }
}