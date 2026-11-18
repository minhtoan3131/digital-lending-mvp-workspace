package com.digitalbank.lending.bff.platform.security.m2m;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for service tokens: how early to renew a token and which scopes to ask for each target.
 * The client id and secret are in the main runtime properties.
 */
@ConfigurationProperties(prefix = "digital-lending.bff.m2m-token")
public record BffM2mTokenProperties(
        long refreshSkewSeconds,
        Targets targets
) {

    /**
     * Throws {@code IllegalStateException} when a setting is missing. Saga and Simulator each need
     * scopes.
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

    public List<String> scopesFor(ServiceTokenTarget target) {
        return switch (target) {
            case SAGA -> targets.saga().scopeList();
            case SIMULATOR -> targets.simulator().scopeList();
        };
    }

    public record Targets(
            Target saga,
            Target simulator
    ) {
    }

    /**
     * The scopes are one text value, separated by spaces.
     */
    public record Target(
            String scopes
    ) {

        public List<String> scopeList() {
            if (scopes == null || scopes.isBlank()) {
                return List.of();
            }

            return Arrays.stream(scopes.trim().split("\\s+"))
                    .filter(scope -> !scope.isBlank())
                    .toList();
        }
    }

    private static void requireScopes(Target target, String propertyName) {
        if (target == null || target.scopeList().isEmpty()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }
}