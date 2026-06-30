package com.digitalbank.lending.saga.platform.security.jwt;

import java.util.Set;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Checks if a JWT is meant for Saga.
 *
 * <p>Service tokens and operator tokens must have a Saga audience.
 */
public final class SagaAudienceJwtValidator implements OAuth2TokenValidator<Jwt> {

    private final Set<String> acceptedAudiences;

    public SagaAudienceJwtValidator(Set<String> acceptedAudiences) {
        this.acceptedAudiences = Set.copyOf(acceptedAudiences);
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        boolean accepted = jwt.getAudience().stream()
                .anyMatch(acceptedAudiences::contains);

        if (accepted) {
            return OAuth2TokenValidatorResult.success();
        }

        OAuth2Error error = new OAuth2Error(
                "invalid_token",
                "JWT audience does not contain required Saga audience",
                null
        );
        return OAuth2TokenValidatorResult.failure(error);
    }
}