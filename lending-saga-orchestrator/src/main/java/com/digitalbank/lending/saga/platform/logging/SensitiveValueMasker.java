package com.digitalbank.lending.saga.platform.logging;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Masks sensitive values before text is written to logs or safe error data.
 *
 * <p>This class replaces common token and secret patterns with
 * {@code <masked>}. It supports Bearer tokens, form values, and simple JSON
 * string fields.
 *
 * <p>This is a safety helper only. Application code should still avoid
 * logging tokens, secrets, passwords, and raw sensitive payloads.
 */
@Component
public class SensitiveValueMasker {

    /**
     * Matches Authorization Bearer token values.
     */
    private static final Pattern BEARER_TOKEN =
            Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+");

    /**
     * Matches sensitive values in form-encoded text.
     */
    private static final Pattern FORM_SECRET =
            Pattern.compile("(?i)(client_secret|password|access_token|refresh_token)=([^&\\s]+)");

    /**
     * Matches sensitive values in simple JSON text.
     */
    private static final Pattern JSON_SECRET =
            Pattern.compile("(?i)\"(clientSecret|client_secret|password|accessToken|access_token|refreshToken|refresh_token)\"\\s*:\\s*\"[^\"]*\"");

    /**
     * Masks common sensitive values in the given text.
     *
     * <p>If the input is {@code null}, blank, or has no supported sensitive
     * pattern, the original value is returned.
     *
     * @param value the text to mask
     * @return the masked text
     */
    public String mask(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }

        String masked = BEARER_TOKEN.matcher(value).replaceAll("Bearer <masked>");
        masked = FORM_SECRET.matcher(masked).replaceAll("$1=<masked>");
        masked = JSON_SECRET.matcher(masked).replaceAll("\"$1\":\"<masked>\"");

        return masked;
    }
}