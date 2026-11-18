package com.digitalbank.lending.saga.platform.error;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Writes the standard error response when authentication fails (HTTP 401).
 *
 * <p>It never exposes the exception message. It writes the response directly, because Spring
 * Security handles this before the request reaches a controller.</p>
 */
@Component
public class SagaAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;
    private final SagaApiErrorResponseFactory responseFactory;

    public SagaAuthenticationEntryPoint(
            ObjectMapper objectMapper,
            SagaApiErrorResponseFactory responseFactory
    ) {
        this.objectMapper = objectMapper;
        this.responseFactory = responseFactory;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        String correlationId = correlationId(request);

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(CorrelationContext.HEADER_NAME, correlationId);

        objectMapper.writeValue(
                response.getOutputStream(),
                responseFactory.create(SagaErrorCode.UNAUTHORIZED, correlationId)
        );
    }

    /**
     * Returns the correlation ID set by the filter, or {@code unknown}.
     */
    private String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        return "unknown";
    }
}