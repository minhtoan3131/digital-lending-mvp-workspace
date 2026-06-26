package com.digitalbank.lending.bff.foundation.context;

import java.time.Instant;

/**
 * Holds common data for one customer request.
 *
 * <p>This object is used inside the BFF application. It gives application code
 * the request correlation ID, request time, and checked customer identity.
 *
 * <p>The correlation ID is used to trace one request in logs and later calls.
 * The request time is the time when this context is created.
 *
 * <p>All fields are required. They must not be blank or {@code null}.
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