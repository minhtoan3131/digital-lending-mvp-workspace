package com.digitalbank.lending.bff.platform.error;

import com.digitalbank.lending.bff.platform.correlation.CorrelationIdResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Writes the HTTP 403 error response when an authenticated request is not allowed, for example when
 * the token has no required scope. The body does not tell which scope or rule failed, and it never
 * shows the raw security exception.
 */
@Component
public final class BffAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    BffAccessDeniedHandler(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        String correlationId = CorrelationIdResolver.from(request);

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("X-Correlation-ID", correlationId);

        ApiErrorResponse body = ApiErrorResponse.of(
                BffErrorCode.FORBIDDEN.name(),
                "You do not have permission to perform this request",
                false,
                List.of(),
                correlationId,
                Instant.now(clock)
        );

        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
