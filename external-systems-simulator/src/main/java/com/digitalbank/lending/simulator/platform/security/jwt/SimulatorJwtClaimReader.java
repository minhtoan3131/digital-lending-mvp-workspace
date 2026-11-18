package com.digitalbank.lending.simulator.platform.security.jwt;

import java.util.Arrays;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads the {@code azp} (authorized party) and {@code scope} claims from a JWT. It validates
 * nothing and never logs the JWT.
 */
public final class SimulatorJwtClaimReader {

    private SimulatorJwtClaimReader() {
    }

    public static String authorizedParty(Jwt jwt) {
        return jwt.getClaimAsString("azp");
    }

    /**
     * Splits the space-separated {@code scope} claim. Missing or blank scope gives an empty list.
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