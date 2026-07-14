package com.digitalbank.lending.bff.platform.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Tests JWT validators used by the BFF.
 *
 * <p>These tests check the BFF audience validator and the customer required
 * claims validator.
 *
 * <p>The tests use local JWT objects. They do not call Keycloak.
 */
class BffJwtValidatorTest {

    @Test
    void audienceValidator_ShouldAcceptToken_WhenAudienceIsExpected() {
        Jwt jwt = baseJwt()
                .audience(List.of("lending-bff-gateway"))
                .build();

        assertThat(new BffAudienceJwtValidator("lending-bff-gateway").validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void audienceValidator_ShouldRejectToken_WhenAudienceIsWrong() {
        Jwt jwt = baseJwt()
                .audience(List.of("another-service"))
                .build();

        assertThat(new BffAudienceJwtValidator("lending-bff-gateway").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidator_ShouldAcceptToken_WhenCustomerClaimsAreValid() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "CIF000001")
                .claim("primaryAccountRef", "ACC-000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void requiredClaimsValidator_ShouldRejectToken_WhenCifCodeIsMissing() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("primaryAccountRef", "ACC-000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidator_ShouldRejectToken_WhenCifCodeFormatIsInvalid() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "cif-000001")
                .claim("primaryAccountRef", "ACC-000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidator_ShouldRejectToken_WhenPrimaryAccountRefIsMissing() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "CIF000001")
                .build();

        assertThat(new CustomerRequiredClaimsJwtValidator().validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void requiredClaimsValidator_ShouldRejectToken_WhenPrimaryAccountRefFormatIsInvalid() {
        Jwt jwt = baseJwt()
                .subject("customer-user-001")
                .claim("cifCode", "CIF000001")
                .claim("primaryAccountRef", "account 1")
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
