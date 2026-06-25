package com.digitalbank.lending.simulator.platform.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "digital-lending.simulator")
public record SimulatorRuntimeProperties(
        Keycloak keycloak,
        Database database
) {
    public void validate() {
        requireNonBlank(keycloak.issuerUri(), "digital-lending.simulator.keycloak.issuer-uri");
        requireNonBlank(keycloak.audience(), "digital-lending.simulator.keycloak.audience");

        requireNonBlank(database.url(), "digital-lending.simulator.database.url");
        requireNonBlank(database.username(), "digital-lending.simulator.database.username");
        requireNonBlank(database.password(), "digital-lending.simulator.database.password");
    }

    public record Keycloak(
            String issuerUri,
            String audience
    ) {
    }

    public record Database(
            String url,
            String username,
            String password
    ) {
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }
}