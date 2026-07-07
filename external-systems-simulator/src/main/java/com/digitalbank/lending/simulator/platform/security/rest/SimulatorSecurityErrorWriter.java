package com.digitalbank.lending.simulator.platform.security.rest;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Writes simple security error responses for the Simulator.
 *
 * <p>This class is used when a request has no valid token or does not have
 * enough permission.
 *
 * <p>The response is small and safe. It only contains an error code and a clear
 * message.
 *
 * <p>This writer must not write the raw token, Authorization header, JWT
 * claims, client secret, or internal exception detail.
 */
@Component
class SimulatorSecurityErrorWriter {

    /**
     * Writes a JSON error response.
     *
     * @param response the HTTP response
     * @param status the HTTP status code
     * @param code the public error code
     * @param message the public error message
     * @throws IOException when the response cannot be written
     */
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