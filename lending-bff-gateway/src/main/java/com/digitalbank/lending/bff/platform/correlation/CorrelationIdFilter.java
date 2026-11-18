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
import com.digitalbank.lending.bff.platform.security.LoanApplicationPublicRoutes;


/**
 * Resolves the correlation ID of each request from {@code X-Correlation-ID}.
 *
 * <p>The public application read and sign routes accept only UUID v4. Other routes accept any UUID.
 * A missing or unusable value is replaced by a new UUID v4. The ID goes to the request attribute,
 * the
 * response header and the MDC.</p>
 *
 * <p>This filter runs before the other filters, so security error responses also have the
 * header.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
final class CorrelationIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        boolean requireVersionFour = LoanApplicationPublicRoutes.matches(request);
        String correlationId = resolveCorrelationId(
                request.getHeader(CorrelationContext.HEADER_NAME), requireVersionFour);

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
     * Read and sign routes need UUID v4 because the web layer and Saga use that rule.
     * A bad client value is replaced, never sent downstream.
     */
    private static String resolveCorrelationId(String rawValue, boolean requireVersionFour) {
        if (rawValue != null && !rawValue.isBlank()) {
            try {
                UUID parsed = UUID.fromString(rawValue);
                if (!requireVersionFour || (parsed.version() == 4 && parsed.variant() == 2)) {
                    return parsed.toString();
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return UUID.randomUUID().toString();
    }

}