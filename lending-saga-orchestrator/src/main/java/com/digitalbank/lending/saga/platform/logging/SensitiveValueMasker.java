package com.digitalbank.lending.saga.platform.logging;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Masks sensitive values before text is written to logs or error data.
 *
 * <p>It replaces Bearer tokens, form values and simple JSON string fields with {@code <masked>}. It
 * is only a safety net. Code should still avoid logging secrets.</p>
 */
@Component
public class SensitiveValueMasker {

    private static final Pattern BEARER_TOKEN =
            Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+");

    private static final Pattern FORM_SECRET =
            Pattern.compile("(?i)(client_secret|password|access_token|refresh_token)=([^&\\s]+)");

    private static final Pattern JSON_SECRET =
            Pattern.compile("(?i)\"(clientSecret|client_secret|password|accessToken|access_token|refreshToken|refresh_token)\"\\s*:\\s*\"[^\"]*\"");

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