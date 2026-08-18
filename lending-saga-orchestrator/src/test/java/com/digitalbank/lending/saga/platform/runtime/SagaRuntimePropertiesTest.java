package com.digitalbank.lending.saga.platform.runtime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Protects the syntax and range contract of Saga network destinations.
 */
class SagaRuntimePropertiesTest {

    @Test
    void validate_ShouldRejectSimulatorBaseUrl_WhenSchemeIsNotHttp() {
        SagaRuntimeProperties properties = validProperties(
                "file:///tmp/simulator",
                "127.0.0.1",
                9092);

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simulator-base-url");
    }

    @Test
    void validate_ShouldRejectGrpcHost_WhenHostContainsUrlSyntax() {
        SagaRuntimeProperties properties = validProperties(
                "http://127.0.0.1:8082",
                "http://127.0.0.1",
                9092);

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simulator-grpc-host");
    }

    @Test
    void validate_ShouldRejectGrpcPort_WhenPortIsOutsideRange() {
        SagaRuntimeProperties properties = validProperties(
                "http://127.0.0.1:8082",
                "127.0.0.1",
                65_536);

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simulator-grpc-port");
    }

    /**
     * Builds a valid baseline SagaRuntimeProperties instance with customizable downstream endpoints.
     *
     * @param simulatorBaseUrl the Simulator HTTP base URL
     * @param grpcHost the Simulator bare gRPC host
     * @param grpcPort the Simulator gRPC port number
     * @return a fully populated, valid {@link SagaRuntimeProperties} instance
     */
    static SagaRuntimeProperties validProperties(
            String simulatorBaseUrl,
            String grpcHost,
            int grpcPort) {
        return new SagaRuntimeProperties(
                new SagaRuntimeProperties.Keycloak(
                        "http://127.0.0.1:8446/realms/digital-lending-mvp",
                        "http://127.0.0.1:8446/realms/digital-lending-mvp/"
                                + "protocol/openid-connect/token",
                        "lending-saga-orchestrator",
                        "lending-saga-orchestrator",
                        "lending-bff-gateway"),
                new SagaRuntimeProperties.ServiceClient(
                        "lending-saga-orchestrator",
                        "test-secret"),
                new SagaRuntimeProperties.Database(
                        "jdbc:postgresql://127.0.0.1:5432/saga_db",
                        "saga_user",
                        "test-password"),
                new SagaRuntimeProperties.Downstream(
                        simulatorBaseUrl,
                        grpcHost,
                        grpcPort,
                        true));
    }
}

