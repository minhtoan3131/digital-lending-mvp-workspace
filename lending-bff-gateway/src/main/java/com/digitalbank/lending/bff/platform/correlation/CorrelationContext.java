package com.digitalbank.lending.bff.platform.correlation;

/**
 * Holds common names for correlation ID handling.
 *
 * <p>The BFF uses these names to read, store, log, and return the
 * correlation ID for one HTTP request.
 *
 * <p>This class has only constants. It has no state and must not be
 * created as an object.
 */

public final class CorrelationContext {

    public static final String HEADER_NAME = "X-Correlation-ID";
    public static final String MDC_KEY = "correlationId";
    public static final String REQUEST_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";

    private CorrelationContext() {
    }
}