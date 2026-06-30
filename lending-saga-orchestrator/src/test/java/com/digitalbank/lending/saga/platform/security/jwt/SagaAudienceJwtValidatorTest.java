package com.digitalbank.lending.saga.platform.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Tests Saga JWT audience validation.
 *
 * <p>These tests check that Saga only accepts tokens with an allowed
 * Saga audience.
 *
 * <p>The tests use local JWT objects. They do not call Keycloak.
 */
class SagaAudienceJwtValidatorTest {

    @Test
    void audienceValidator_ShouldAcceptToken_WhenTokenHasAllowedSagaAudience() {
        SagaAudienceJwtValidator validator = new SagaAudienceJwtValidator(
                Set.of("lending-saga-orchestrator")
        );

        assertThat(validator.validate(jwtWithAudience(List.of("lending-saga-orchestrator"))).hasErrors())
                .isFalse();
    }

    @Test
    void audienceValidator_ShouldRejectToken_WhenTokenHasNoAllowedSagaAudience() {
        SagaAudienceJwtValidator validator = new SagaAudienceJwtValidator(
                Set.of("lending-saga-orchestrator")
        );

        assertThat(validator.validate(jwtWithAudience(List.of("lending-bff-gateway"))).hasErrors())
                .isTrue();
    }

    /**
     * Creates a test JWT with the given audience.
     *
     * @param audience the JWT audience claim
     * @return a test JWT
     */
    private static Jwt jwtWithAudience(List<String> audience) {
        return new Jwt(
                "token-value",
                Instant.parse("2026-06-30T00:00:00Z"),
                Instant.parse("2026-06-30T00:05:00Z"),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "http://127.0.0.1:8446/realms/digital-lending-mvp",
                        "aud", audience,
                        "scope", "lending.saga.invoke"
                )
        );
    }
}