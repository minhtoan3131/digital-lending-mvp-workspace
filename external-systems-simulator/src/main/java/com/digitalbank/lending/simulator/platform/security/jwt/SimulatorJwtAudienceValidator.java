package com.digitalbank.lending.simulator.platform.security.jwt;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Accepts only tokens whose audience contains the Simulator audience. This blocks tokens
 * issued for other services, such as BFF or Saga. Issuer, signature, expiry, client and scope are
 * checked elsewhere.
 */
public final class SimulatorJwtAudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public SimulatorJwtAudienceValidator(String expectedAudience) {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            throw new IllegalArgumentException("expectedAudience must not be blank");
        }
        this.expectedAudience = expectedAudience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (token.getAudience().contains(expectedAudience)) {
            return OAuth2TokenValidatorResult.success();
        }

        OAuth2Error error = new OAuth2Error(
                "invalid_token",
                "Required audience is missing",
                null
        );

        return OAuth2TokenValidatorResult.failure(error);
    }
}