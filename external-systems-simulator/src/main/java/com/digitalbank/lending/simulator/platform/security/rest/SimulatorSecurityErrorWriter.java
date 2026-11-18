package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Writes small, safe JSON security errors (code and message only). It never writes tokens,
 * headers, claims, secrets or exception details.
 */
@Component
class SimulatorSecurityErrorWriter {

    void write(
            HttpServletResponse response,
            int status,
            String code,
            String message
    ) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        String body = """
                {"error":{"code":"%s","message":"%s"}}
                """.formatted(code, message);

        response.getWriter().write(body);
    }
}