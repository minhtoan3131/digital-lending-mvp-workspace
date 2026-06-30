package com.digitalbank.lending.saga.platform.security.jwt;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads simple claim values from a JWT.
 *
 * <p>This class is small on purpose. It only supports the claims
 * used by Saga security foundation.
 */
public final class JwtClaimSetReader {

    private JwtClaimSetReader() {
    }

    /**
     * Reads the OAuth scope claim.
     *
     * <p>The scope claim is a string with values separated by spaces.
     *
     * @param jwt the JWT
     * @return the scope set
     */
    public static Set<String> scopes(Jwt jwt) {
        String scope = jwt.getClaimAsString("scope");
        if (scope == null || scope.isBlank()) {
            return Set.of();
        }

        return Arrays.stream(scope.trim().split("\\s+"))
                .filter(value -> !value.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Reads the roles claim.
     *
     * <p>The roles claim must be an array in this MVP.
     *
     * @param jwt the JWT
     * @return the role set
     */
    public static Set<String> roles(Jwt jwt) {
        Object rawRoles = jwt.getClaim("roles");

        if (!(rawRoles instanceof Collection<?> values)) {
            return Set.of();
        }

        return values.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(value -> !value.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Checks if the JWT audience has one value.
     *
     * @param jwt the JWT
     * @param expectedAudience the expected audience
     * @return true when the audience exists
     */
    public static boolean hasAudience(Jwt jwt, String expectedAudience) {
        return expectedAudience != null
                && !expectedAudience.isBlank()
                && jwt.getAudience().contains(expectedAudience);
    }
}