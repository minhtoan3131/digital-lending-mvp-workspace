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
 * Adds a correlation ID to every HTTP request.
 *
 * <p>It reuses a valid {@code X-Correlation-ID} header, or creates a new ID. It stores the ID in
 * the
 * request attribute, response header, {@link CorrelationContext} and MDC. It runs first, so later
 * filters, security handlers and controllers use the same ID.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    private final CorrelationIdResolver resolver;

    public CorrelationIdFilter(CorrelationIdResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * Always clears the context at the end, so data does not leak to another request.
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