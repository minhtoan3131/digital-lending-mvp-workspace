package com.digitalbank.lending.bff.platform.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class BffJwtValidatorTest {

    @Test
    void audienceValidatorAcceptsExpectedAudience() {
        Jwt jwt = baseJwt()
                .audience(List.of("lending-bff-gateway"))
                .build();

        assertThat(new BffAudienceJwtValidator("lending-bff-gateway").validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void audienceValidatorRejectsWrongAudience() {
        Jwt jwt = baseJwt()
                .audience(List.of("another-service"))
                .build();

        assertThat(new BffAudienceJwtValidator("lending-bff-gateway").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidatorAcceptsSubjectAndCifCode() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "CIF000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void requiredClaimsValidatorRejectsMissingCifCode() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidatorRejectsInvalidCifCodeFormat() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "cif-000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isTrue();
    }

    private static Jwt.Builder baseJwt() {
        Instant now = Instant.now();

        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300));
    }
}