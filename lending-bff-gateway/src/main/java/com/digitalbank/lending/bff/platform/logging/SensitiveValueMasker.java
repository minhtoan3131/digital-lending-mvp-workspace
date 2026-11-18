package com.digitalbank.lending.bff.platform.logging;

import java.util.regex.Pattern;

/**
 * Masks Bearer tokens, client secrets and passwords in text, and sensitive HTTP headers
 * ({@code Authorization}, {@code Cookie}, {@code Set-Cookie}). It is a safety net, not a reason to
 * log
 * request bodies, tokens, secrets or personal data.
 */
public final class SensitiveValueMasker {

    private static final Pattern AUTHORIZATION_BEARER =
            Pattern.compile("(?i)(Authorization\\s*[:=]\\s*Bearer\\s+)[A-Za-z0-9._~+/=-]+");

    private static final Pattern CLIENT_SECRET =
            Pattern.compile("(?i)(client_secret\\s*[=:]\\s*)[^\\s&]+");

    private static final Pattern PASSWORD =
            Pattern.compile("(?i)(password\\s*[=:]\\s*)[^\\s&]+");

    private SensitiveValueMasker() {
    }

    public static String mask(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }

        String masked = AUTHORIZATION_BEARER.matcher(value).replaceAll("$1<masked>");
        masked = CLIENT_SECRET.matcher(masked).replaceAll("$1<masked>");
        masked = PASSWORD.matcher(masked).replaceAll("$1<masked>");
        return masked;
    }

    public static String maskHeader(String headerName, String headerValue) {
        if (headerName == null) {
            return mask(headerValue);
        }

        if ("authorization".equalsIgnoreCase(headerName)
                || "cookie".equalsIgnoreCase(headerName)
                || "set-cookie".equalsIgnoreCase(headerName)) {
            return "<masked>";
        }

        return mask(headerValue);
    }
}