package com.digitalbank.lending.bff.platform.security.m2m;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds M2M token settings for the BFF.
 *
 * <p>These settings are loaded from runtime properties.
 * They tell the BFF when to refresh a service token and which scopes
 * to request for each downstream service.
 *
 * <p>The BFF uses these settings when it gets service tokens for Saga
 * or Simulator.
 *
 * <p>This record does not store the service client id or secret.
 * Those values are stored in the main runtime properties.
 *
 * @param refreshSkewSeconds the safety window before token expiry
 * @param targets token settings for each downstream service
 */
@ConfigurationProperties(prefix = "digital-lending.bff.m2m-token")
public record BffM2mTokenProperties(
        long refreshSkewSeconds,
        Targets targets
) {

    /**
     * Checks that required M2M token settings are present.
     *
     * <p>The refresh skew must not be negative. Saga and Simulator must
     * both have configured scopes.
     *
     * @throws IllegalStateException if a required setting is missing or invalid
     */
    public void validate() {
        if (refreshSkewSeconds < 0) {
            throw new IllegalStateException("digital-lending.bff.m2m-token.refresh-skew-seconds must not be negative");
        }
        if (targets == null) {
            throw new IllegalStateException("digital-lending.bff.m2m-token.targets is required");
        }
        requireScopes(targets.saga(), "digital-lending.bff.m2m-token.targets.saga.scopes");
        requireScopes(targets.simulator(), "digital-lending.bff.m2m-token.targets.simulator.scopes");
    }

    /**
     * Returns the configured scopes for a target service.
     *
     * @param target the downstream service that needs a token
     * @return the scope list for the target service
     */
    public List<String> scopesFor(ServiceTokenTarget target) {
        return switch (target) {
            case SAGA -> targets.saga().scopeList();
            case SIMULATOR -> targets.simulator().scopeList();
        };
    }

    /**
     * Holds token settings for all downstream services.
     *
     * @param saga token settings for Saga
     * @param simulator token settings for Simulator
     */
    public record Targets(
            Target saga,
            Target simulator
    ) {
    }

    /**
     * Holds token settings for one downstream service.
     *
     * @param scopes space-separated scopes for the token request
     */
    public record Target(
            String scopes
    ) {

        /**
         * Returns scopes as a list.
         *
         * <p>The property value is stored as text. This method splits it by
         * spaces and removes blank values.
         *
         * @return the configured scope list
         */
        public List<String> scopeList() {
            if (scopes == null || scopes.isBlank()) {
                return List.of();
            }

            return Arrays.stream(scopes.trim().split("\\s+"))
                    .filter(scope -> !scope.isBlank())
                    .toList();
        }
    }

    /**
     * Checks that a target has at least one scope.
     *
     * @param target the target token settings
     * @param propertyName the property name used in the error message
     * @throws IllegalStateException if the target or its scopes are missing
     */
    private static void requireScopes(Target target, String propertyName) {
        if (target == null || target.scopeList().isEmpty()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }
}