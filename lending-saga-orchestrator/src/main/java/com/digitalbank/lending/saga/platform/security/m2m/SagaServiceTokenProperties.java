package com.digitalbank.lending.saga.platform.security.m2m;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds timeout, cache and exact-scope settings for Saga service tokens.
 */
@ConfigurationProperties(prefix = "digital-lending.saga.service-token")
public record SagaServiceTokenProperties(
        Duration connectTimeout,
        Duration responseTimeout,
        long refreshSkewSeconds,
        Scopes scopes) {

    static final Duration MAX_NETWORK_TIMEOUT = Duration.ofSeconds(30);
    static final long MAX_REFRESH_SKEW_SECONDS = 300;

    /**
     * Validates that network timeouts, cache skew window, and security scopes
     * adhere to runtime safety bounds and exact security contracts.
     */
    public void validate() {
        requirePositiveAndBounded(connectTimeout, "connect-timeout");
        requirePositiveAndBounded(responseTimeout, "response-timeout");

        if (refreshSkewSeconds < 0 || refreshSkewSeconds > MAX_REFRESH_SKEW_SECONDS) {
            throw new IllegalStateException(
                    "service-token.refresh-skew-seconds must be between 0 and 300");
        }

        if (scopes == null) {
            throw new IllegalStateException("service-token.scopes is required");
        }

        requireExact(scopes.aml(), "simulator.aml.invoke", "scopes.aml");
        requireExact(scopes.cic(), "simulator.cic.invoke", "scopes.cic");
        requireExact(scopes.ekyc(), "simulator.ekyc.invoke", "scopes.ekyc");
        requireExact(scopes.rule(), "simulator.rule.invoke", "scopes.rule");
    }


    /**
     * Enforces that a duration property is strictly positive and does not exceed
     * the maximum allowable network timeout.
     *
     * @param value the configured duration value
     * @param property the configuration property name used in error messages
     */
    private static void requirePositiveAndBounded(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException("service-token." + property + " must be positive");
        }
        if (value.compareTo(MAX_NETWORK_TIMEOUT) > 0) {
            throw new IllegalStateException(
                    "service-token." + property + " must not exceed 30 seconds");
        }
    }



    public String scopeFor(ServiceTokenOperation operation) {
        return switch (operation) {
            case AML -> scopes.aml();
            case CIC -> scopes.cic();
            case EKYC -> scopes.ekyc();
            case RULE -> scopes.rule();
        };
    }

    public record Scopes(String aml, String cic, String ekyc, String rule) {
    }

    private static void requirePositive(Duration value, String property) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException("service-token." + property + " must be positive");
        }
    }

    private static void requireExact(String actual, String expected, String property) {
        if (!expected.equals(actual)) {
            throw new IllegalStateException("service-token." + property + " must be " + expected);
        }
    }
}

