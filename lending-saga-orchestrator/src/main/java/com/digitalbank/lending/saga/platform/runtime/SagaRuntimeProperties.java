package com.digitalbank.lending.saga.platform.runtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds runtime settings for the Saga app.
 *
 * <p>The app reads these values from application config or environment variables.
 * The app must fail fast when a required value is missing.
 */
@ConfigurationProperties(prefix = "digital-lending.saga")
public record SagaRuntimeProperties(
        Keycloak keycloak,
        ServiceClient serviceClient,
        Database database,
        Downstream downstream
) {

    /**
     * Checks required runtime settings.
     *
     * <p>This method is called when the app starts.
     */
    public void validate() {
        if (keycloak == null) {
            throw new IllegalStateException("digital-lending.saga.keycloak is required");
        }
        if (serviceClient == null) {
            throw new IllegalStateException("digital-lending.saga.service-client is required");
        }
        if (database == null) {
            throw new IllegalStateException("digital-lending.saga.database is required");
        }
        if (downstream == null) {
            throw new IllegalStateException("digital-lending.saga.downstream is required");
        }

        requireNonBlank(keycloak.issuerUri(), "digital-lending.saga.keycloak.issuer-uri");
        requireNonBlank(keycloak.tokenEndpoint(), "digital-lending.saga.keycloak.token-endpoint");
        requireNonBlank(keycloak.serviceAudience(), "digital-lending.saga.keycloak.service-audience");
        requireNonBlank(keycloak.operatorAudience(), "digital-lending.saga.keycloak.operator-audience");
        requireNonBlank(keycloak.trustedBffClientId(), "digital-lending.saga.keycloak.trusted-bff-client-id");

        requireNonBlank(serviceClient.clientId(), "digital-lending.saga.service-client.client-id");
        requireNonBlank(serviceClient.clientSecret(), "digital-lending.saga.service-client.client-secret");

        requireNonBlank(database.url(), "digital-lending.saga.database.url");
        requireNonBlank(database.username(), "digital-lending.saga.database.username");
        requireNonBlank(database.password(), "digital-lending.saga.database.password");

        requireNonBlank(downstream.simulatorBaseUrl(), "digital-lending.saga.downstream.simulator-base-url");
        requireNonBlank(
                downstream.simulatorGrpcHost(),
                "digital-lending.saga.downstream.simulator-grpc-host");
        if (downstream.simulatorGrpcPort() < 1 || downstream.simulatorGrpcPort() > 65_535) {
            throw new IllegalStateException(
                    "digital-lending.saga.downstream.simulator-grpc-port is invalid");
        }

    }

    /**
     * Holds Keycloak settings for Saga.
     */
    public record Keycloak(
            String issuerUri,
            String tokenEndpoint,
            String serviceAudience,
            String operatorAudience,
            String trustedBffClientId
    ) {
    }

    /**
     * Holds Saga service client settings.
     */
    public record ServiceClient(
            String clientId,
            String clientSecret
    ) {
    }

    /**
     * Holds Saga database settings.
     */
    public record Database(
            String url,
            String username,
            String password
    ) {
    }

    /**
     * Holds downstream service settings.
     */
    public record Downstream(
            String simulatorBaseUrl,
            String simulatorGrpcHost,
            int simulatorGrpcPort,
            boolean simulatorGrpcPlaintext) {
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required runtime property: " + propertyName);
        }
    }
}