package com.digitalbank.lending.saga.platform.error;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Writes the W0 security error contract for internal application read/sign.
 *
 * <p>Security configuration selects this handler only for the two exact
 * method/path matchers. Existing endpoints keep their foundation handlers.
 * Authentication exception messages and tokens are never written or logged.</p>
 */
@Component
public final class InternalLoanApplicationSecurityErrorHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final SagaApiErrorResponseFactory responseFactory;

    public InternalLoanApplicationSecurityErrorHandler(
            ObjectMapper objectMapper,
            SagaApiErrorResponseFactory responseFactory) {
        this.objectMapper = objectMapper;
        this.responseFactory = responseFactory;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        write(request, response, HttpStatus.UNAUTHORIZED, SagaErrorCode.AUTHENTICATION_REQUIRED);
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception) throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, SagaErrorCode.ACCESS_DENIED);
    }

    private void write(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            SagaErrorCode code) throws IOException {
        Object attribute = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        String correlationId = attribute instanceof String value ? value : "unknown";
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(CorrelationContext.HEADER_NAME, correlationId);
        objectMapper.writeValue(
                response.getOutputStream(), responseFactory.create(code, correlationId));
    }
}
