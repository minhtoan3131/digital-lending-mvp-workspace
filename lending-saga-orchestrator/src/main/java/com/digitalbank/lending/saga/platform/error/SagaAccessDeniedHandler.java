package com.digitalbank.lending.saga.platform.error;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Writes the standard Saga error response when access is denied.
 *
 * <p>This handler is used by Spring Security when a request has been
 * authenticated but does not have enough permission to access the endpoint.
 *
 * <p>It returns HTTP 403 with the standard {@link ApiErrorResponse} body and
 * the {@code X-Correlation-ID} response header.
 *
 * <p>This class does not expose the access denied exception message to the
 * caller.
 */
@Component
public class SagaAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final SagaApiErrorResponseFactory responseFactory;

    /**
     * Creates the access denied handler.
     *
     * @param objectMapper the object mapper used to write the JSON response
     * @param responseFactory the factory used to create safe error responses
     */
    public SagaAccessDeniedHandler(
            ObjectMapper objectMapper,
            SagaApiErrorResponseFactory responseFactory
    ) {
        this.objectMapper = objectMapper;
        this.responseFactory = responseFactory;
    }

    /**
     * Handles an authorization failure.
     *
     * <p>This method writes the response directly because Spring Security
     * handles access denied errors before the request reaches a controller.
     *
     * @param request the current HTTP request
     * @param response the current HTTP response
     * @param accessDeniedException the access denied exception
     * @throws IOException when the response body cannot be written
     */
    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        String correlationId = correlationId(request);

        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(CorrelationContext.HEADER_NAME, correlationId);

        objectMapper.writeValue(
                response.getOutputStream(),
                responseFactory.create(SagaErrorCode.FORBIDDEN, correlationId)
        );
    }

    /**
     * Reads the correlation ID from the current request.
     *
     * <p>The correlation filter stores the resolved value as a request
     * attribute before Spring Security handles the request. If the value is
     * not available, this method returns {@code unknown}.
     *
     * @param request the current HTTP request
     * @return the correlation ID, or {@code unknown}
     */
    private String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        return "unknown";
    }
}