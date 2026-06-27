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
 * Writes a standard BFF error response for access denied errors.
 *
 * <p>This class is used by Spring Security when a request is authenticated
 * but is not allowed to access an API. For example, the customer token is
 * valid but does not have the required scope.
 *
 * <p>The response uses HTTP {@code 403}. It also includes
 * {@code X-Correlation-ID} and a standard JSON error body.
 *
 * <p>This class does not expose the raw security exception to the client.
 */
@Component
public final class BffAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Creates the access denied handler.
     *
     * @param objectMapper the JSON writer used for the error body
     * @param clock the clock used to create the response time
     */
    BffAccessDeniedHandler(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Writes the response for an access denied error.
     *
     * <p>This method returns a black-box error message. It does not tell the
     * client which scope or rule failed.
     *
     * @param request the current HTTP request
     * @param response the current HTTP response
     * @param accessDeniedException the Spring Security access denied exception
     * @throws IOException if the response body cannot be written
     */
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
