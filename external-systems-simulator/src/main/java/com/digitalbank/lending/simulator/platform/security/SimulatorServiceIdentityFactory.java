package com.digitalbank.lending.simulator.platform.security;

import com.digitalbank.lending.simulator.platform.security.jwt.SimulatorJwtClaimReader;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Builds a {@link SimulatorServiceIdentity} from a validated JWT. The caller must be a trusted
 * service client and have at least one supported simulator scope. Otherwise access is denied.
 */
@Component
public class SimulatorServiceIdentityFactory {

    private final SimulatorSecurityProperties properties;

    public SimulatorServiceIdentityFactory(SimulatorSecurityProperties properties) {
        this.properties = properties;
    }

    /**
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