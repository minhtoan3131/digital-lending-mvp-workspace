package com.digitalbank.lending.saga.platform.security.m2m;

import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;

import java.time.*;
import java.util.Objects;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.*;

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
     * Verifies least privilege principle: each operation obtains and caches a token
     * for its own exact scope.
     *
     * @throws Exception if request recording or parsing fails
     */
    @Test
    void getToken_ShouldUseIndependentCacheAndScope_ForEachOperation() throws Exception {
        server.enqueue(json("""
                {"access_token":"aml-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"cic-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"ekyc-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"rule-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"fee-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"core-token","token_type":"Bearer","expires_in":300}
                """));
        server.enqueue(json("""
                {"access_token":"status-token","token_type":"Bearer","expires_in":300}
                """));
        KeycloakClientCredentialsTokenProvider provider = provider();

        ServiceToken aml = provider.getToken(ServiceTokenOperation.AML);
        ServiceToken cic = provider.getToken(ServiceTokenOperation.CIC);
        ServiceToken ekyc = provider.getToken(ServiceTokenOperation.EKYC);
        ServiceToken rule = provider.getToken(ServiceTokenOperation.RULE);
        ServiceToken fee = provider.getToken(ServiceTokenOperation.FEE);
        ServiceToken core = provider.getToken(ServiceTokenOperation.CORE_DISBURSE);
        ServiceToken status = provider.getToken(ServiceTokenOperation.CORE_STATUS_READ);

        assertThat(aml.accessToken()).isEqualTo("aml-token");
        assertThat(cic.accessToken()).isEqualTo("cic-token");
        assertThat(ekyc.accessToken()).isEqualTo("ekyc-token");
        assertThat(rule.accessToken()).isEqualTo("rule-token");
        assertThat(fee.accessToken()).isEqualTo("fee-token");
        assertThat(core.accessToken()).isEqualTo("core-token");
        assertThat(status.accessToken()).isEqualTo("status-token");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.aml.invoke");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.cic.invoke");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.ekyc.invoke");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.rule.invoke");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.fee.invoke");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.core.disburse");
        assertThat(server.takeRequest().getBody().readUtf8())
                .contains("scope=simulator.core.status.read");

        assertThat(provider.getToken(ServiceTokenOperation.AML)).isSameAs(aml);
        assertThat(provider.getToken(ServiceTokenOperation.CIC)).isSameAs(cic);
        assertThat(server.getRequestCount()).isEqualTo(7);
    }


    /**
     * Verifies that a token is refreshed before it enters the unsafe expiry
     * window configured by refreshSkewSeconds.
     */
    @Test
    void getToken_ShouldRefresh_WhenCachedTokenEntersRefreshSkew() {
        server.enqueue(json("""
                {"access_token":"first-token","token_type":"Bearer","expires_in":60}
                """));
        server.enqueue(json("""
                {"access_token":"second-token","token_type":"Bearer","expires_in":300}
                """));
        MutableClock clock = new MutableClock(
                Instant.parse("2026-08-07T00:00:00Z"),
                ZoneOffset.UTC);
        KeycloakClientCredentialsTokenProvider provider = provider(clock);

        ServiceToken first = provider.getToken(ServiceTokenOperation.CIC);
        clock.advance(Duration.ofSeconds(31));
        ServiceToken second = provider.getToken(ServiceTokenOperation.CIC);

        assertThat(first.accessToken()).isEqualTo("first-token");
        assertThat(second.accessToken()).isEqualTo("second-token");
        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    /**
     * Verifies that the provider fails safely when the returned token type is not Bearer.
     */
    @Test
    void getToken_ShouldFailSafely_WhenTokenTypeIsNotBearer() {
        server.enqueue(json("""
                {"access_token":"raw-secret","token_type":"Basic","expires_in":300}
                """));

        assertThatThrownBy(() -> provider().getToken(ServiceTokenOperation.AML))
                .isInstanceOf(ServiceTokenUnavailableException.class)
                .hasMessage("Identity provider returned an invalid service token")
                .hasMessageNotContaining("raw-secret");
    }

    /**
     * Verifies that the provider fails safely when the returned token lifetime
     * does not exceed the configured refresh skew duration.
     */
    @Test
    void getToken_ShouldFailSafely_WhenTokenLifetimeDoesNotExceedSkew() {
        server.enqueue(json("""
                {"access_token":"raw-secret","token_type":"Bearer","expires_in":30}
                """));

        assertThatThrownBy(() -> provider().getToken(ServiceTokenOperation.AML))
                .isInstanceOf(ServiceTokenUnavailableException.class)
                .hasMessage("Identity provider returned an unusable service token")
                .hasMessageNotContaining("raw-secret");
    }
    @Test
    void validate_ShouldAcceptProperties_WhenEveryScopeIsExact() {
        assertThatCode(tokenProperties()::validate).doesNotThrowAnyException();
    }

    /**
     * The read operation must not get a token that can send a transfer.
     */
    @Test
    void validate_ShouldFail_WhenCoreStatusReadScopeIsWrong() {
        SagaServiceTokenProperties properties = tokenProperties("simulator.core.disburse");

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("scopes.core-status-read");
    }



    /**
     * Constructs a default token provider instance using a fixed UTC clock.
     *
     * @return configured token provider instance
     */
    private KeycloakClientCredentialsTokenProvider provider() {
        return provider(Clock.fixed(
                Instant.parse("2026-08-07T00:00:00Z"),
                ZoneOffset.UTC));
    }

    /**
     * Constructs a token provider instance using a specified clock for time manipulation.
     *
     * @param clock system or mutable clock instance
     * @return configured token provider instance
     */
    private KeycloakClientCredentialsTokenProvider provider(Clock clock) {
        RestClient client = RestClient.builder().build();
        return new KeycloakClientCredentialsTokenProvider(
                client,
                runtimeProperties(),
                tokenProperties(),
                clock);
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
        return tokenProperties("simulator.core.status.read");
    }

    private static SagaServiceTokenProperties tokenProperties(String coreStatusReadScope) {
        return new SagaServiceTokenProperties(
                Duration.ofMillis(500),
                Duration.ofSeconds(2),
                30,
                new SagaServiceTokenProperties.Scopes(
                        "simulator.aml.invoke",
                        "simulator.cic.invoke",
                        "simulator.ekyc.invoke",
                        "simulator.rule.invoke",
                        "simulator.fee.invoke",
                        "simulator.core.disburse",
                        coreStatusReadScope));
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

    /**
     * Test clock implementation that allows advancing the current instant
     * deterministically without relying on Thread.sleep.
     */
    private static final class MutableClock extends Clock {

        private Instant current;
        private final ZoneId zone;

        private MutableClock(Instant current, ZoneId zone) {
            this.current = Objects.requireNonNull(current);
            this.zone = Objects.requireNonNull(zone);
        }

        /**
         * Advances the clock's current instant by the specified duration.
         *
         * @param duration time duration to advance
         */
        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return new MutableClock(current, newZone);
        }

        @Override
        public Instant instant() {
            return current;
        }
    }


}

