package com.digitalbank.lending.simulator.journal;

import java.util.regex.Pattern;

/**
 * Cleans short text before it goes into the call journal. It masks Bearer tokens, access
 * and refresh tokens, client secrets and passwords, replaces line breaks and tabs with spaces,
 * and limits the text to 256 characters.
 *
 * <p>It does not parse raw payloads, because the journal must never store them.</p>
 */
public final class SimulatorCallJournalSanitizer {

    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+"
    );

    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)(access_token|refresh_token|client_secret|password)\\s*[:=]\\s*[^\\s,;]+"
    );

    private SimulatorCallJournalSanitizer() {
    }

    /**
     * Returns null for blank input. Sensitive values become {@code ***}.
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