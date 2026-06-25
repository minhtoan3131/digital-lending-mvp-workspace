package com.digitalbank.lending.saga.platform.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "digital-lending.saga")
public record SagaRuntimeProperties(
        Keycloak keycloak,
        ServiceClient serviceClient,
        Database database,
        Downstream downstream
) {
    public void validate() {
        requireNonBlank(keycloak.issuerUri(), "digital-lending.saga.keycloak.issuer-uri");
        requireNonBlank(keycloak.tokenEndpoint(), "digital-lending.saga.keycloak.token-endpoint");
        requireNonBlank(keycloak.serviceAudience(), "digital-lending.saga.keycloak.service-audience");
        requireNonBlank(keycloak.operatorAudience(), "digital-lending.saga.keycloak.operator-audience");

        requireNonBlank(serviceClient.clientId(), "digital-lending.saga.service-client.client-id");
        requireNonBlank(serviceClient.clientSecret(), "digital-lending.saga.service-client.client-secret");

        requireNonBlank(database.url(), "digital-lending.saga.database.url");
        requireNonBlank(database.username(), "digital-lending.saga.database.username");
        requireNonBlank(database.password(), "digital-lending.saga.database.password");

        requireNonBlank(downstream.simulatorBaseUrl(), "digital-lending.saga.downstream.simulator-base-url");
    }

    public record Keycloak(
            String issuerUri,
            String tokenEndpoint,
            String serviceAudience,
            String operatorAudience
    ) {
    }

    public record ServiceClient(
            String clientId,
            String clientSecret
    ) {
    }

    public record Database(
            String url,
            String username,
            String password
    ) {
    }

    public record Downstream(
            String simulatorBaseUrl
    ) {
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }
}