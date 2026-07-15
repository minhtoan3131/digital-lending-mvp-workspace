package com.digitalbank.lending.bff.platform.error;

import com.digitalbank.lending.bff.platform.correlation.CorrelationIdResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Writes a standard BFF error response for authentication failures.
 *
 * <p>This class is used by Spring Security when a request has no valid
 * authentication. For example, the request has no Bearer token, has an
 * invalid token, or has an expired token.
 *
 * <p>The response uses HTTP {@code 401}. It also includes
 * {@code X-Correlation-ID} and a standard JSON error body.
 *
 * <p>This class does not expose the raw security exception to the client.
 */
@Component
public final class BffAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Creates the authentication entry point.
     *
     * @param objectMapper the JSON writer used for the error body
     * @param clock the clock used to create the response time
     */
    BffAuthenticationEntryPoint(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Writes the response for an authentication failure.
     *
     * <p>This method returns a black-box error message. It does not tell the
     * client which token check failed.
     *
     * @param request the current HTTP request
     * @param response the current HTTP response
     * @param authException the Spring Security authentication exception
     * @throws IOException if the response body cannot be written
     */
    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        String correlationId = CorrelationIdResolver.from(request);

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setHeader("X-Correlation-ID", correlationId);

        ApiErrorResponse body = ApiErrorResponse.of(
                BffErrorCode.UNAUTHORIZED.name(),
                "Authentication is required",
                false,
                List.of(),
                correlationId,
                Instant.now(clock)
        );

        objectMapper.writeValue(response.getOutputStream(), body);
    }
}