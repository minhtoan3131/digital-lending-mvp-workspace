package com.digitalbank.lending.bff.platform.security.m2m;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/**
 * Tests the Keycloak client credentials service token provider.
 *
 * <p>These tests check that the provider can request a service token,
 * reuse a cached token, and return a clean exception when the token
 * endpoint fails.
 *
 * <p>The tests use a fake token endpoint. They do not call real Keycloak.
 *
 * <p>The tests also check that raw access tokens are not exposed by
 * {@code toString()}.
 */
class KeycloakClientCredentialsTokenProviderTest {

    private static final Instant NOW = Instant.parse("2026-06-25T00:00:00Z");

    @Test
    void getToken_ShouldReturnServiceToken_WhenEndpointReturnsValidResponse() {
        FakeTokenRestClientFactory fake = FakeTokenRestClientFactory.success(
                """
                {
                  "access_token": "service-token-001",
                  "expires_in": 300,
                  "refresh_expires_in": 0,
                  "token_type": "Bearer",
                  "not-before-policy": 0,
                  "scope": "lending.saga.invoke"
                }
                """
        );

        ServiceTokenProvider provider = newProvider(fake.restClient(), fake.tokenEndpoint());

        ServiceToken token = provider.getToken(ServiceTokenTarget.SAGA);

        assertThat(token.accessToken()).isEqualTo("service-token-001");
        assertThat(token.tokenType()).isEqualTo("Bearer");
        assertThat(token.expiresAt()).isEqualTo(NOW.plusSeconds(300));
        assertThat(token.authorizationHeaderValue()).isEqualTo("Bearer service-token-001");
    }

    @Test
    void toString_ShouldMaskRawToken_WhenServiceTokenIsPrinted() {
        ServiceToken token = new ServiceToken(
                "eyJhbGciOiJSUzI1NiJ9.payload.signature",
                "Bearer",
                NOW.plusSeconds(300)
        );

        assertThat(token.toString())
                .contains("accessToken=<masked>")
                .doesNotContain("eyJhbGciOiJSUzI1NiJ9");
    }

    @Test
    void getToken_ShouldReuseCachedToken_WhenTokenIsStillUsable() {
        FakeTokenRestClientFactory fake = FakeTokenRestClientFactory.success(
                """
                {
                  "access_token": "service-token-001",
                  "token_type": "Bearer",
                  "expires_in": 300
                }
                """
        );

        ServiceTokenProvider provider = newProvider(fake.restClient(), fake.tokenEndpoint());

        ServiceToken first = provider.getToken(ServiceTokenTarget.SAGA);
        ServiceToken second = provider.getToken(ServiceTokenTarget.SAGA);

        assertThat(second).isSameAs(first);
        assertThat(fake.requestCount()).isEqualTo(1);
    }

    @Test
    void getToken_ShouldThrowCleanException_WhenTokenEndpointFails() {
        FakeTokenRestClientFactory fake = FakeTokenRestClientFactory.serverError();

        ServiceTokenProvider provider = newProvider(fake.restClient(), fake.tokenEndpoint());

        assertThatThrownBy(() -> provider.getToken(ServiceTokenTarget.SAGA))
                .isInstanceOf(ServiceTokenUnavailableException.class)
                .hasMessage("Unable to obtain service token from identity provider")
                .hasMessageNotContaining("client_secret")
                .hasMessageNotContaining("local_bff_service_client_secret");
    }

    private static KeycloakClientCredentialsTokenProvider newProvider(RestClient restClient, String tokenEndpoint) {
        return new KeycloakClientCredentialsTokenProvider(
                restClient,
                runtimeProperties(tokenEndpoint),
                tokenProperties(),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    private static BffRuntimeProperties runtimeProperties(String tokenEndpoint) {
        return new BffRuntimeProperties(
                new BffRuntimeProperties.Keycloak(
                        "http://127.0.0.1:8446/realms/digital-lending-mvp",
                        "lending-bff-gateway",
                        tokenEndpoint
                ),
                new BffRuntimeProperties.ServiceClient(
                        "lending-bff-gateway",
                        "local_bff_service_client_secret"
                ),
                new BffRuntimeProperties.Downstream(
                        "http://127.0.0.1:8081",
                        "http://127.0.0.1:8082"
                )
        );
    }

    private static BffM2mTokenProperties tokenProperties() {
        return new BffM2mTokenProperties(
                30,
                new BffM2mTokenProperties.Targets(
                        new BffM2mTokenProperties.Target("lending.saga.invoke"),
                        new BffM2mTokenProperties.Target("simulator.crm.read simulator.core.balance.read simulator.dms.write")
                )
        );
    }
}