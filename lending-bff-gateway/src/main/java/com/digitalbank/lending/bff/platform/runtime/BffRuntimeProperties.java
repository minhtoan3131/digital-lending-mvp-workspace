package com.digitalbank.lending.bff.platform.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "digital-lending.bff")
public record BffRuntimeProperties(
        Keycloak keycloak,
        ServiceClient serviceClient,
        Downstream downstream
) {
    public void validate() {

        requireNonNull(keycloak, "digital-lending.bff.keycloak");
        requireNonNull(serviceClient, "digital-lending.bff.service-client");
        requireNonNull(downstream, "digital-lending.bff.downstream");

        requireNonBlank(keycloak.issuerUri(), "digital-lending.bff.keycloak.issuer-uri");
        requireNonBlank(keycloak.audience(), "digital-lending.bff.keycloak.audience");
        requireNonBlank(keycloak.tokenEndpoint(), "digital-lending.bff.keycloak.token-endpoint");
        requireNonBlank(serviceClient.clientId(), "digital-lending.bff.service-client.client-id");
        requireNonBlank(serviceClient.clientSecret(), "digital-lending.bff.service-client.client-secret");
        requireNonBlank(downstream.sagaBaseUrl(), "digital-lending.bff.downstream.saga-base-url");
        requireNonBlank(downstream.simulatorBaseUrl(), "digital-lending.bff.downstream.simulator-base-url");
    }

    public record Keycloak(
            String issuerUri,
            String audience,
            String tokenEndpoint
    ) {
    }

    public record ServiceClient(
            String clientId,
            String clientSecret
    ) {
    }

    public record Downstream(
            String sagaBaseUrl,
            String simulatorBaseUrl
    ) {
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }

    private static void requireNonNull(Object value, String propertyName) {
        if (value == null) {
            throw new IllegalStateException("Missing required runtime property group: " + propertyName);
        }
    }
}