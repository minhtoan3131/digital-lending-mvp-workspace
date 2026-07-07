package com.digitalbank.lending.simulator.platform.security.jwt;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Validates that a JWT is meant for the Simulator.
 *
 * <p>This validator checks the audience claim. The token must contain the
 * expected Simulator audience before it can be accepted by the Simulator
 * security boundary.
 *
 * <p>This protects the Simulator from tokens that were issued for another
 * service, such as BFF or Saga.
 *
 * <p>This validator only checks audience. Other checks, such as issuer,
 * signature, expiration, trusted client, and scope, are handled by other parts
 * of the security configuration.
 */
public final class SimulatorJwtAudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    /**
     * Creates the audience validator.
     *
     * @param expectedAudience the audience value required by the Simulator
     */
    public SimulatorJwtAudienceValidator(String expectedAudience) {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            throw new IllegalArgumentException("expectedAudience must not be blank");
        }
        this.expectedAudience = expectedAudience;
    }

    /**
     * Checks whether the token contains the expected Simulator audience.
     *
     * @param token the JWT to validate
     * @return success when the audience is valid; otherwise, failure
     */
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