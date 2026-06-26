package com.digitalbank.lending.bff.platform.security.jwt;

import java.util.Objects;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;


/**
 * Checks that the JWT is for the BFF service.
 *
 * <p>This class checks the {@code aud} claim in the JWT.
 * The JWT must contain the audience name of this BFF.
 *
 * <p>A token can come from the correct Keycloak realm, but it can be for
 * another service. In that case, this BFF must not accept it.
 *
 * <p>This class only checks the audience. Other checks, like issuer,
 * signature, expiration, and algorithm, are done by other JWT validators.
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