package com.digitalbank.lending.bff.platform.logging;

import java.util.regex.Pattern;

/**
 * Masks sensitive values before they are written to logs.
 *
 * <p>This class hides Bearer tokens, client secrets, and passwords in text.
 * It can also mask sensitive HTTP headers such as {@code Authorization},
 * {@code Cookie}, and {@code Set-Cookie}.
 *
 * <p>This class is a safety helper. It does not replace careful logging.
 * Code should still avoid logging full request bodies, tokens, secrets,
 * or personal data.
 *
 */
public final class SensitiveValueMasker {

    private static final Pattern AUTHORIZATION_BEARER =
            Pattern.compile("(?i)(Authorization\\s*[:=]\\s*Bearer\\s+)[A-Za-z0-9._~+/=-]+");

    private static final Pattern CLIENT_SECRET =
            Pattern.compile("(?i)(client_secret\\s*[=:]\\s*)[^\\s&]+");

    private static final Pattern PASSWORD =
            Pattern.compile("(?i)(password\\s*[=:]\\s*)[^\\s&]+");

    /**
     * Prevents creating this utility class.
     */
    private SensitiveValueMasker() {
    }

    /**
     * Masks sensitive values inside text.
     *
     * <p>If the text contains a Bearer token, client secret, or password,
     * the sensitive value is replaced with {@code <masked>}.
     *
     * @param value the text to mask
     * @return the masked text, or the original value if it is null or blank
     */
    public static String mask(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }

        String masked = AUTHORIZATION_BEARER.matcher(value).replaceAll("$1<masked>");
        masked = CLIENT_SECRET.matcher(masked).replaceAll("$1<masked>");
        masked = PASSWORD.matcher(masked).replaceAll("$1<masked>");
        return masked;
    }

    /**
     * Masks a HTTP header value when the header may contain secrets.
     *
     * <p>{@code Authorization}, {@code Cookie}, and {@code Set-Cookie}
     * are always fully masked. Other headers are scanned by {@link #mask(String)}.
     *
     * @param headerName the HTTP header name
     * @param headerValue the HTTP header value
     * @return the masked header value
     */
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