package com.digitalbank.lending.saga.platform.correlation;

/**
 * Holds the correlation ID for the current request.
 *
 * <p>The correlation ID is used to connect response, error body, and log
 * lines for the same request.
 *
 * <p>This class also defines the shared names used by Saga correlation
 * support: HTTP header name, MDC key, and request attribute name.
 *
 * <p>This is a technical request context only. It is not a customer context,
 * operator context, idempotency context, or financial trace context.
 */
public final class CorrelationContext {

    /**
     * HTTP header used to receive and return the correlation ID.
     */
    public static final String HEADER_NAME = "X-Correlation-ID";

    /**
     * MDC key used to write the correlation ID into log lines.
     */
    public static final String MDC_KEY = "correlationId";

    /**
     * Request attribute used to store the resolved correlation ID.
     */
    public static final String REQUEST_ATTRIBUTE = CorrelationContext.class.getName() + ".correlationId";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private CorrelationContext() {
    }

    /**
     * Stores the correlation ID for the current request thread.
     *
     * @param correlationId the correlation ID
     */
    public static void set(String correlationId) {
        CURRENT.set(correlationId);
    }

    /**
     * Returns the correlation ID for the current request thread.
     *
     * @return the current correlation ID, or {@code null} when none is set
     */
    public static String currentOrNull() {
        return CURRENT.get();
    }

    /**
     * Clears the correlation ID from the current request thread.
     *
     * <p>This must be called after request processing to avoid leaking data
     * to another request that may reuse the same thread.
     */
    public static void clear() {
        CURRENT.remove();
    }
}