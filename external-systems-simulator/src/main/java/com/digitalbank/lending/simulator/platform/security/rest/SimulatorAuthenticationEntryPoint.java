package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Returns a simple 401 for a missing or invalid token. It never returns tokens, claims or
 * internal details.
 */
@Component
class SimulatorAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SimulatorSecurityErrorWriter errorWriter;

    SimulatorAuthenticationEntryPoint(SimulatorSecurityErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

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