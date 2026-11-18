package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Returns a simple 403 for a valid token without permission. It never returns tokens, claims
 * or internal details.
 */
@Component
class SimulatorAccessDeniedHandler implements AccessDeniedHandler {

    private final SimulatorSecurityErrorWriter errorWriter;

    SimulatorAccessDeniedHandler(SimulatorSecurityErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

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