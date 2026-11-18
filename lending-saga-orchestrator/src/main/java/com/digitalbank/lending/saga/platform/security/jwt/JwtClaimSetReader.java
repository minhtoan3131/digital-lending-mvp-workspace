package com.digitalbank.lending.saga.platform.security.jwt;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads the few JWT claims used by the Saga security foundation.
 */
public final class JwtClaimSetReader {

    private JwtClaimSetReader() {
    }

    /**
     * The scope claim is a string with values separated by spaces.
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
     * The roles claim must be an array in this MVP.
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

    public static boolean hasAudience(Jwt jwt, String expectedAudience) {
        return expectedAudience != null
                && !expectedAudience.isBlank()
                && jwt.getAudience().contains(expectedAudience);
    }
}