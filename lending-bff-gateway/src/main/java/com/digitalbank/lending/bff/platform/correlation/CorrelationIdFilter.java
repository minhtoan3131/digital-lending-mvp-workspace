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
 * Resolves the correlation ID for each HTTP request.
 *
 * <p>This filter reads {@code X-Correlation-ID} from the request. Public
 * application read/sign routes accept only UUID v4. Other routes accept a
 * UUID as before. Missing or unusable values are replaced by a new UUID v4.
 * Accepted values are returned in canonical form.</p>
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
     * Resolves the public trace ID before security or controller code runs.
     *
     * <p>Read/sign require UUID v4 because their application boundary and Saga
     * use that contract. Other routes retain the existing UUID behavior.
     * Missing or unusable client values are replaced, not copied downstream.</p>
     */
    private static String resolveCorrelationId(String rawValue, boolean requireVersionFour) {
        if (rawValue != null && !rawValue.isBlank()) {
            try {
                UUID parsed = UUID.fromString(rawValue);
                if (!requireVersionFour || (parsed.version() == 4 && parsed.variant() == 2)) {
                    return parsed.toString();
                }
            } catch (IllegalArgumentException ignored) {
                // Replace an unusable client trace ID with a fresh UUID v4.
            }
        }
        return UUID.randomUUID().toString();
    }

}