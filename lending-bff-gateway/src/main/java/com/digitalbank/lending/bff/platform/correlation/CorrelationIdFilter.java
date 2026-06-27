package com.digitalbank.lending.bff.platform.correlation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Resolves the correlation ID for each HTTP request.
 *
 * <p>This filter reads {@code X-Correlation-ID} from the request.
 * If the value is a valid UUID, the BFF uses it. If it is missing or
 * invalid, the BFF creates a new UUID.
 *
 * <p>The resolved correlation ID is put into the request attribute,
 * response header, and MDC. This helps application code and logs use
 * the same ID for one request.
 *
 * <p>This filter runs before other filters, so security error responses
 * can also include {@code X-Correlation-ID}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
final class CorrelationIdFilter extends OncePerRequestFilter {

    /**
     * Adds a correlation ID to the current request.
     *
     * <p>The ID is stored in three places:
     * request attribute, response header, and MDC.
     * The MDC value is removed when the request is done.
     *
     * @param request the current HTTP request
     * @param response the current HTTP response
     * @param filterChain the next filter in the chain
     * @throws ServletException if the next filter fails
     * @throws IOException if the next filter cannot read or write data
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String correlationId = resolveCorrelationId(request.getHeader(CorrelationContext.HEADER_NAME));

        request.setAttribute(CorrelationContext.REQUEST_ATTRIBUTE, correlationId);
        response.setHeader(CorrelationContext.HEADER_NAME, correlationId);
        MDC.put(CorrelationContext.MDC_KEY, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(CorrelationContext.MDC_KEY);
        }
    }

    /**
     * Returns a valid correlation ID.
     *
     * <p>If the client sends a valid UUID, this method returns it in
     * canonical form. If not, this method creates a new UUID.
     *
     * @param rawValue the raw header value from the request
     * @return a valid correlation ID
     */
    private static String resolveCorrelationId(String rawValue) {
        if (rawValue != null && !rawValue.isBlank()) {
            try {
                return UUID.fromString(rawValue).toString();
            } catch (IllegalArgumentException ignored) {
                // Invalid client-provided correlation ID is replaced by a new canonical UUID.
            }
        }

        return UUID.randomUUID().toString();
    }
}