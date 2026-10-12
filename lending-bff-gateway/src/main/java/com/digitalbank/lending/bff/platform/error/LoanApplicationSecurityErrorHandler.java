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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Writes safe authentication and scope errors for the public read/sign routes.
 *
 * <p>Security failures happen before controller advice can handle them. This
 * handler never writes or logs tokens, exception messages, or customer claims.
 * Existing BFF routes continue to use their existing security handlers.</p>
 */
@Component
public final class LoanApplicationSecurityErrorHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public LoanApplicationSecurityErrorHandler(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Returns a neutral 401 for missing, invalid, or expired customer tokens. */
    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        write(request, response, 401, BffErrorCode.AUTHENTICATION_REQUIRED,
                "Authentication is required.");
    }

    /** Returns a neutral 403 without revealing the missing scope or rule. */
    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception) throws IOException {
        write(request, response, 403, BffErrorCode.ACCESS_DENIED, "Access is denied.");
    }

    private void write(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            BffErrorCode code,
            String message) throws IOException {
        String correlationId = CorrelationIdResolver.from(request);
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("X-Correlation-ID", correlationId);
        ApiErrorResponse body = ApiErrorResponse.of(
                code.name(), message, false, List.of(), correlationId, Instant.now(clock));
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
