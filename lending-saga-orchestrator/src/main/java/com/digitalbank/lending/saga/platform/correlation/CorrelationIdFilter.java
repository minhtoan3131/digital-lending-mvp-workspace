package com.digitalbank.lending.saga.platform.correlation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Adds correlation ID support to every HTTP request.
 *
 * <p>This filter reads {@code X-Correlation-ID} from the request. If the
 * value is valid, it reuses the value. If the value is missing or invalid,
 * it creates a new correlation ID.
 *
 * <p>The resolved correlation ID is stored in the request attribute,
 * returned in the response header, stored in {@link CorrelationContext},
 * and added to MDC so log lines can include it.
 *
 * <p>The filter runs with highest precedence so later filters, security
 * handlers, controllers, and exception handlers can use the same
 * correlation ID.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    private final CorrelationIdResolver resolver;

    /**
     * Creates the filter with the correlation ID resolver.
     *
     * @param resolver the resolver used to validate or create correlation IDs
     */
    public CorrelationIdFilter(CorrelationIdResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * Resolves and stores the correlation ID for the current request.
     *
     * <p>The value is available during the whole request processing chain.
     * It is always cleared at the end to avoid leaking data to another
     * request that may reuse the same thread.
     *
     * @param request the current HTTP request
     * @param response the current HTTP response
     * @param filterChain the next filter chain
     * @throws ServletException when the next filter fails with a servlet error
     * @throws IOException when the next filter fails with an I/O error
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String correlationId = resolver.resolve(request.getHeader(CorrelationContext.HEADER_NAME));

        request.setAttribute(CorrelationContext.REQUEST_ATTRIBUTE, correlationId);
        response.setHeader(CorrelationContext.HEADER_NAME, correlationId);

        CorrelationContext.set(correlationId);
        MDC.put(CorrelationContext.MDC_KEY, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(CorrelationContext.MDC_KEY);
            CorrelationContext.clear();
        }
    }
}