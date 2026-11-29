package com.digitalbank.lending.simulator.platform.security;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.time.Instant;
import java.util.List;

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

    private static Jwt serviceJwt(String token, String clientId, String scope) {
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer("http://localhost/realms/digital-lending-mvp")
                .audience(List.of("external-systems-simulator"))
                .subject(clientId)
                .claim("azp", clientId)
                .claim("scope", scope)
                .issuedAt(Instant.parse("2026-07-04T00:00:00Z"))
                .expiresAt(Instant.parse("2026-07-04T01:00:00Z"))
                .build();
    }

    @Bean
    @Primary
    JwtDecoder testSimulatorJwtDecoder() {
        return token -> switch (token) {

            case "saga-aml-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.aml.invoke");

            case "saga-cic-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.cic.invoke");

            case "saga-ekyc-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.ekyc.invoke");

            case "saga-rule-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.rule.invoke");

            case "saga-fee-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.fee.invoke");

            case "saga-core-disburse-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.core.disburse");

            case "saga-core-status-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.core.status.read");

            case "saga-core-balance-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.core.balance.read");

            case "saga-wrong-scope-token" ->
                    serviceJwt(token, "lending-saga-orchestrator", "simulator.crm.read");

            case "bff-aml-token" ->
                    serviceJwt(token, "lending-bff-gateway", "simulator.aml.invoke");

            case "bff-cic-token" ->
                    serviceJwt(token, "lending-bff-gateway", "simulator.cic.invoke");

            case "bff-ekyc-token" ->
                    serviceJwt(token, "lending-bff-gateway", "simulator.ekyc.invoke");

            case "bff-rule-token" ->
                    serviceJwt(token, "lending-bff-gateway", "simulator.rule.invoke");

            case "invalid-token", "wrong-audience-token", "expired-token" ->
                    throw new BadJwtException("Rejected test token");

            default -> throw new BadJwtException("Unknown test token");

        };
    }



}