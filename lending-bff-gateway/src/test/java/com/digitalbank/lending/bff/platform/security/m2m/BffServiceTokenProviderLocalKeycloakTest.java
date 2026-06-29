package com.digitalbank.lending.bff.platform.security.m2m;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Tests the service token provider with local Keycloak.
 *
 * <p>This test uses the {@code local} profile and calls the real local
 * Keycloak container.
 *
 * <p>The test only runs when {@code RUN_LOCAL_KEYCLOAK_TESTS=true}.
 * This keeps normal test runs fast and stable.
 *
 * <p>The test checks that the BFF can get a Saga service token and that
 * the token is masked when printed.
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "RUN_LOCAL_KEYCLOAK_TESTS", matches = "true")
class BffServiceTokenProviderLocalKeycloakTest {

    @Autowired
    private ServiceTokenProvider serviceTokenProvider;

    @Test
    void serviceTokenProvider_ShouldReturnSagaServiceToken_WhenLocalKeycloakIsEnabled() {
        ServiceToken token = serviceTokenProvider.getToken(ServiceTokenTarget.SAGA);

        assertThat(token.accessToken()).isNotBlank();
        assertThat(token.authorizationHeaderValue()).startsWith("Bearer ");
        assertThat(token.toString()).contains("accessToken=<masked>");
        assertThat(token.toString()).doesNotContain(token.accessToken());
    }
}