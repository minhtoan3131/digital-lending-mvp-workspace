package com.digitalbank.lending.simulator.platform.security;

import java.time.Instant;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Test JWT decoder configuration for Simulator security tests.
 *
 * <p>This configuration replaces the normal JWT decoder in tests.
 *
 * <p>It lets tests use a stable Service Token result without calling Keycloak.
 * This keeps security tests simple, fast, and easy to repeat.
 *
 * <p>The test token represents a trusted BFF service caller with one Simulator
 * scope.
 *
 * <p>This class is only for tests. It must not be used by local runtime or
 * production-like runtime.
 */
@TestConfiguration
public class TestSimulatorJwtDecoderConfiguration {

    /**
     * Creates a test JWT decoder for Simulator tests.
     *
     * @return the test JWT decoder
     */
    @Bean
    @Primary
    JwtDecoder testSimulatorJwtDecoder() {
        return token -> Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer("http://localhost/realms/digital-lending-mvp")
                .audience(List.of("external-systems-simulator"))
                .subject("test-service")
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "simulator.crm.read")
                .issuedAt(Instant.parse("2026-07-04T00:00:00Z"))
                .expiresAt(Instant.parse("2026-07-04T01:00:00Z"))
                .build();
    }
}