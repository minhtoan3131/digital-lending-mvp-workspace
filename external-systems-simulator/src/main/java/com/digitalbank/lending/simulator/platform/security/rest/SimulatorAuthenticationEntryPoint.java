package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Handles requests that are not authenticated.
 *
 * <p>This class is used when a request has no token or has an invalid token.
 *
 * <p>It returns a simple 401 response. The response tells the caller that
 * authentication is required.
 *
 * <p>This class must not return the raw token, Authorization header, JWT
 * claims, or internal error detail.
 */
@Component
class SimulatorAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SimulatorSecurityErrorWriter errorWriter;

    /**
     * Creates the authentication entry point.
     *
     * @param errorWriter the writer for safe security error responses
     */
    SimulatorAuthenticationEntryPoint(SimulatorSecurityErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    /**
     * Writes the unauthenticated response.
     *
     * @param request the HTTP request
     * @param response the HTTP response
     * @param authException the authentication error
     * @throws IOException when the response cannot be written
     */
    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        errorWriter.write(
                response,
                HttpStatus.UNAUTHORIZED.value(),
                "UNAUTHORIZED",
                "Authentication is required"
        );
    }
}