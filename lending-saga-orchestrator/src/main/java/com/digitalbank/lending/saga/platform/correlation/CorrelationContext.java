package com.digitalbank.lending.saga.platform.correlation;

/**
 * Holds the correlation ID for the current request.
 *
 * <p>It connects the response, error body and log lines of one request. It also defines the shared
 * names: HTTP header, MDC key and request attribute. It is a technical context only.</p>
 */
public final class CorrelationContext {

    public static final String HEADER_NAME = "X-Correlation-ID";

    public static final String MDC_KEY = "correlationId";

    public static final String REQUEST_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private CorrelationContext() {
    }

    public static void set(String correlationId) {
        CURRENT.set(correlationId);
    }

    public static String currentOrNull() {
        return CURRENT.get();
    }

    /**
     * Call it after the request ends, so data does not leak to another request on the same thread.
     */
    public static void clear() {
        CURRENT.remove();
    }
}