package com.digitalbank.lending.simulator.platform.security;

import com.digitalbank.lending.simulator.platform.security.jwt.SimulatorJwtClaimReader;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Creates a Simulator service identity from a validated JWT.
 *
 * <p>This factory is used after the token has passed the basic JWT checks, such
 * as signature, issuer, audience, and expiration.
 *
 * <p>Its role is to apply Simulator-specific rules:
 *
 * <ul>
 *     <li>the caller must be a trusted service client</li>
 *     <li>the token must contain at least one supported simulator scope</li>
 * </ul>
 *
 * <p>If the token belongs to an unknown client or has no supported simulator
 * scope, the request is denied.
 *
 * <p>The returned identity is safe for application code to use. It contains only
 * the service client ID and scopes. It does not contain the raw token or any
 * customer identity data.
 */
@Component
public class SimulatorServiceIdentityFactory {

    private final SimulatorSecurityProperties properties;

    /**
     * Creates the service identity factory.
     *
     * @param properties the Simulator security configuration
     */
    public SimulatorServiceIdentityFactory(SimulatorSecurityProperties properties) {
        this.properties = properties;
    }

    /**
     * Builds the service identity for the current Simulator caller.
     *
     * @param jwt the validated JWT
     * @return the Simulator service identity
     * @throws AccessDeniedException when the caller is not trusted or has no supported scope
     */
    public SimulatorServiceIdentity from(Jwt jwt) {
        String authorizedParty = SimulatorJwtClaimReader.authorizedParty(jwt);
        if (authorizedParty == null || !properties.trustedClientIds().contains(authorizedParty)) {
            throw new AccessDeniedException("Trusted service client is required");
        }

        List<String> scopes = SimulatorJwtClaimReader.scopes(jwt);
        boolean hasSupportedScope = scopes.stream()
                .anyMatch(properties.supportedScopes()::contains);

        if (!hasSupportedScope) {
            throw new AccessDeniedException("Simulator scope is required");
        }

        return new SimulatorServiceIdentity(
                authorizedParty,
                List.copyOf(scopes)
        );
    }
}