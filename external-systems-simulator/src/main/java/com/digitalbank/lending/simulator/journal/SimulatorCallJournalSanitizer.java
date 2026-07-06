package com.digitalbank.lending.simulator.journal;

import java.util.regex.Pattern;

/**
 * Sanitizes short text before it is stored in the Simulator call journal.
 *
 * <p>The journal detail field is used for technical evidence only. It must be
 * safe to print in logs, test output, and local evidence files.
 *
 * <p>This sanitizer removes common sensitive values from the detail text:
 *
 * <ul>
 *     <li>Bearer tokens</li>
 *     <li>access tokens</li>
 *     <li>refresh tokens</li>
 *     <li>client secrets</li>
 *     <li>passwords</li>
 * </ul>
 *
 * <p>The sanitizer also replaces line breaks and tabs with spaces, then limits
 * the final value to 256 characters so it fits the journal table column.
 *
 * <p>This class is intentionally small. It does not try to parse raw request or
 * response payloads because the call journal must not store raw payload data in
 * the first place.
 */
public final class SimulatorCallJournalSanitizer {

    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+"
    );

    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)(access_token|refresh_token|client_secret|password)\\s*[:=]\\s*[^\\s,;]+"
    );

    /**
     * Utility class.
     */
    private SimulatorCallJournalSanitizer() {
    }

    /**
     * Sanitizes a journal detail value.
     *
     * <p>Blank input is converted to {@code null}. Sensitive token or secret
     * values are replaced with {@code ***}. The returned value is never longer
     * than 256 characters.
     *
     * @param value the raw detail value
     * @return the sanitized detail value, or {@code null} when the input is blank
     */
    public static String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String sanitized = value.replaceAll("[\\r\\n\\t]", " ");
        sanitized = BEARER_TOKEN.matcher(sanitized).replaceAll("Bearer ***");
        sanitized = SECRET_ASSIGNMENT.matcher(sanitized).replaceAll("$1=***");

        if (sanitized.length() > 256) {
            return sanitized.substring(0, 256);
        }

        return sanitized;
    }
}