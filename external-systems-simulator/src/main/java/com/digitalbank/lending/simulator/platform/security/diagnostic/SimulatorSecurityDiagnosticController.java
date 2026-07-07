package com.digitalbank.lending.simulator.platform.security.diagnostic;

import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentity;
import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentityFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Diagnostic controller for the Simulator security foundation.
 *
 * <p>This controller is only active in local and test profiles.
 *
 * <p>It gives a small protected endpoint that proves REST security is working.
 * A caller must send a valid Service Token before it can get the service
 * context response.
 *
 * <p>This controller is for local checks and automated tests. It is not a
 * provider API, and it is not an admin API for seed, fault profile, or journal
 * control.
 *
 * <p>The response must not expose the raw token, Authorization header, JWT
 * claims, client secret, or customer data.
 */
@Profile({"local", "test"})
@RestController
@RequestMapping("/simulator/v1/_security")
class SimulatorSecurityDiagnosticController {

    private final SimulatorServiceIdentityFactory identityFactory;

    /**
     * Creates the diagnostic controller.
     *
     * @param identityFactory the factory that builds a safe service identity
     */
    SimulatorSecurityDiagnosticController(SimulatorServiceIdentityFactory identityFactory) {
        this.identityFactory = identityFactory;
    }

    /**
     * Returns the current service context for a valid Service Token.
     *
     * @param jwt the authenticated JWT from Spring Security
     * @return the service context response
     */
    @GetMapping("/service-context")
    SimulatorServiceContextResponse serviceContext(@AuthenticationPrincipal Jwt jwt) {
        SimulatorServiceIdentity identity = identityFactory.from(jwt);

        return new SimulatorServiceContextResponse(
                identity.authorizedParty(),
                identity.scopes(),
                true,
                true
        );
    }
}