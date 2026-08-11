package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Validates the shared wire rules of the underwriting REST providers.
 *
 * <p>This validator accepts only canonical lowercase UUID text. Correlation
 * IDs must also be UUID version 4. It does not normalize invalid input because
 * silently changing provider requests would make contract errors harder to
 * detect.</p>
 */
public final class UnderwritingProviderRequestValidator {

    private static final String UUID_TEXT =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern APPLICATION_REFERENCE = Pattern.compile("^" + UUID_TEXT + "$");
    private static final Pattern CORRELATION_ID = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
    );
    private static final Pattern CUSTOMER_REFERENCE = Pattern.compile("^[A-Z0-9]{6,32}$");

    private UnderwritingProviderRequestValidator() {
    }

    public static void requireOperationReference(String value, String step) {
        if (value == null || value.length() > 64) {
            throw UnderwritingProviderRequestException.invalidRequest();
        }

        Pattern expected = Pattern.compile("^UW-" + UUID_TEXT + "-" + Pattern.quote(step) + "$");
        if (!expected.matcher(value).matches()) {
            throw UnderwritingProviderRequestException.invalidRequest();
        }
    }

    public static void requireApplicationReference(String value) {
        if (value == null || !APPLICATION_REFERENCE.matcher(value).matches()) {
            throw UnderwritingProviderRequestException.invalidRequest();
        }
    }

    public static void requireCustomerReference(String value) {
        if (value == null || !CUSTOMER_REFERENCE.matcher(value).matches()) {
            throw UnderwritingProviderRequestException.invalidRequest();
        }
    }

    public static UUID requireCorrelationId(String value) {
        if (value == null || !CORRELATION_ID.matcher(value).matches()) {
            throw UnderwritingProviderRequestException.invalidRequest();
        }

        return UUID.fromString(value);
    }
}

