package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Handles requests that are authenticated but not allowed.
 *
 * <p>This class is used when a request has a valid token, but the token does
 * not have the needed permission for the Simulator endpoint.
 *
 * <p>It returns a simple 403 response. The response tells the caller that
 * access is denied.
 *
 * <p>This class must not return the raw token, Authorization header, JWT
 * claims, or internal error detail.
 */
@Component
class SimulatorAccessDeniedHandler implements AccessDeniedHandler {

    private final SimulatorSecurityErrorWriter errorWriter;

    /**
     * Creates the access denied handler.
     *
     * @param errorWriter the writer for safe security error responses
     */
    SimulatorAccessDeniedHandler(SimulatorSecurityErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    /**
     * Writes the forbidden response.
     *
     * @param request the HTTP request
     * @param response the HTTP response
     * @param accessDeniedException the access denied error
     * @throws IOException when the response cannot be written
     */
    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        errorWriter.write(
                response,
                HttpStatus.FORBIDDEN.value(),
                "FORBIDDEN",
                "Access is denied"
        );
    }
}