package com.digitalbank.lending.saga.platform.security.m2m;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/**
 * Unit tests for {@link KeycloakClientCredentialsTokenProvider}.
 *
 * <p>Verifies OAuth2 client_credentials token issuance, exact scope handling,
 * in-memory token caching, sensitive string masking, and safe error propagation
 * without Spring context or database dependencies.</p>
 */
class KeycloakClientCredentialsTokenProviderTest {

    private MockWebServer server;

    /**
     * Starts the local MockWebServer before each test execution.
     *
     * @throws Exception if server startup fails
     */
    @BeforeEach
    void startServer() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    /**
     * Shuts down MockWebServer after each test execution to release network ports.
     *
     * @throws Exception if server shutdown fails
     */
    @AfterEach
    void stopServer() throws Exception {
        server.shutdown();
    }

    /**
     * Verifies that requesting a token sends the exact scope required for the operation,
     * reuses the cached token on subsequent calls, and masks access tokens in string output.
     *
     * @throws Exception if request recording or parsing fails
     */
    @Test
    void getToken_ShouldSendExactScopeAndReuseToken_WhenTokenIsUsable() throws Exception {
        server.enqueue(json("""
                {"access_token":"secret-token","token_type":"Bearer","expires_in":300}
                """));
        KeycloakClientCredentialsTokenProvider provider = provider();

        ServiceToken first = provider.getToken(ServiceTokenOperation.CIC);
        ServiceToken second = provider.getToken(ServiceTokenOperation.CIC);

        assertThat(second).isSameAs(first);
        assertThat(server.getRequestCount()).isEqualTo(1);
        RecordedRequest request = server.takeRequest();
        assertThat(request.getBody().readUtf8())
                .contains("grant_type=client_credentials")
                .contains("client_id=lending-saga-orchestrator")
                .contains("client_secret=test-secret")
                .contains("scope=simulator.cic.invoke");
        assertThat(first.toString()).doesNotContain("secret-token");
    }

    /**
     * Verifies that HTTP 500 server errors from the identity provider are sanitized and
     * wrapped into a safe exception without exposing downstream raw error details.
     */
    @Test
    void getToken_ShouldFailSafely_WhenEndpointReturnsServerError() {
        server.enqueue(new MockResponse().setResponseCode(500).setBody("raw-secret-detail"));

        assertThatThrownBy(() -> provider().getToken(ServiceTokenOperation.AML))
                .isInstanceOf(ServiceTokenUnavailableException.class)
                .hasMessage("Unable to obtain a service token")
                .hasMessageNotContaining("raw-secret-detail");
    }

    /**
     * Instantiates the token provider with a fixed clock and mock properties.
     *
     * @return configured token provider instance
     */
    private KeycloakClientCredentialsTokenProvider provider() {
        RestClient client = RestClient.builder().build();
        return new KeycloakClientCredentialsTokenProvider(
                client,
                runtimeProperties(),
                tokenProperties(),
                Clock.fixed(Instant.parse("2026-08-07T00:00:00Z"), ZoneOffset.UTC));
    }

    /**
     * Builds mock runtime properties pointing to the MockWebServer token URL.
     *
     * @return mock runtime properties
     */
    private SagaRuntimeProperties runtimeProperties() {
        return new SagaRuntimeProperties(
                new SagaRuntimeProperties.Keycloak(
                        "http://issuer",
                        server.url("/token").toString(),
                        "lending-saga-orchestrator",
                        "lending-saga-orchestrator",
                        "lending-bff-gateway"),
                new SagaRuntimeProperties.ServiceClient(
                        "lending-saga-orchestrator",
                        "test-secret"),
                new SagaRuntimeProperties.Database("jdbc:test", "user", "password"),
                new SagaRuntimeProperties.Downstream(
                        "http://127.0.0.1:8082",
                        "127.0.0.1",
                        9092,
                        true));
    }

    /**
     * Builds mock service token configuration properties with operational scopes.
     *
     * @return mock service token properties
     */
    private static SagaServiceTokenProperties tokenProperties() {
        return new SagaServiceTokenProperties(
                Duration.ofMillis(500),
                Duration.ofSeconds(2),
                30,
                new SagaServiceTokenProperties.Scopes(
                        "simulator.aml.invoke",
                        "simulator.cic.invoke",
                        "simulator.ekyc.invoke",
                        "simulator.rule.invoke"));
    }

    /**
     * Constructs a standard HTTP 200 JSON MockResponse.
     *
     * @param body JSON response body
     * @return configured MockResponse
     */
    private static MockResponse json(String body) {
        return new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(body);
    }
}

