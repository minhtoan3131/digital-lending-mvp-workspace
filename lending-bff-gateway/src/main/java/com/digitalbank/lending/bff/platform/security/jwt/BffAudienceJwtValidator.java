package com.digitalbank.lending.bff.platform.security.jwt;

import java.util.Objects;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;


/**
 * Checks that the {@code aud} claim contains the BFF audience. A token from the right realm can
 * still
 * be for another service. Other checks (issuer, signature, expiry, algorithm) are done elsewhere.
 */

public final class BffAudienceJwtValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public BffAudienceJwtValidator(String expectedAudience) {
        this.expectedAudience = Objects.requireNonNull(expectedAudience, "expectedAudience must not be null");
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        if (jwt.getAudience().contains(expectedAudience)) {
            return OAuth2TokenValidatorResult.success();
        }

        OAuth2Error error = new OAuth2Error(
                "invalid_token",
                "JWT audience does not contain required BFF audience",
                null
        );

        return OAuth2TokenValidatorResult.failure(error);
    }
}