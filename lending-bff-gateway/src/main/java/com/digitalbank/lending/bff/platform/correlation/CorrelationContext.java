package com.digitalbank.lending.bff.platform.correlation;

/**
 * The names used to read, store, log and return the correlation ID. Constants only.
 */

public final class CorrelationContext {

    public static final String HEADER_NAME = "X-Correlation-ID";
    public static final String MDC_KEY = "correlationId";
    public static final String REQUEST_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";

    private CorrelationContext() {
    }
}