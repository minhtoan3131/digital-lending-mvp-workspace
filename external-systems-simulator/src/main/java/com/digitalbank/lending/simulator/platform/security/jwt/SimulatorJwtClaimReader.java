package com.digitalbank.lending.simulator.platform.security.jwt;

import java.util.Arrays;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Utility for reading Simulator security claims from a JWT.
 *
 * <p>This reader extracts only the claim values needed by the Simulator
 * security foundation.
 *
 * <p>The {@code azp} claim is used as the authorized party, which identifies
 * the service client that called the Simulator. The {@code scope} claim is
 * split into individual simulator scopes.
 *
 * <p>This class does not validate the token signature, issuer, audience,
 * expiration, authorized party, or scopes. Those checks belong to the JWT
 * decoder, validators, and security configuration.
 *
 * <p>This class must not expose or log the raw JWT, Authorization header, or
 * token payload.
 */
public final class SimulatorJwtClaimReader {

    /**
     * Utility class.
     */
    private SimulatorJwtClaimReader() {
    }

    /**
     * Reads the authorized party claim from the JWT.
     *
     * @param jwt the validated JWT
     * @return the authorized party value from the {@code azp} claim
     */
    public static String authorizedParty(Jwt jwt) {
        return jwt.getClaimAsString("azp");
    }

    /**
     * Reads simulator scopes from the JWT.
     *
     * <p>The OAuth2 {@code scope} claim is expected to contain space-separated
     * scope values. Missing or blank scope is treated as an empty scope list.
     *
     * @param jwt the validated JWT
     * @return the list of scope values
     */
    public static List<String> scopes(Jwt jwt) {
        String scope = jwt.getClaimAsString("scope");
        if (scope == null || scope.isBlank()) {
            return List.of();
        }

        return Arrays.stream(scope.split(" "))
                .filter(value -> !value.isBlank())
                .toList();
    }
}