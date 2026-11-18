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
 * Protected diagnostic endpoint, active only in local and test profiles. A valid Service
 * Token returns the service context. It is not a provider or admin API and never returns tokens,
 * claims or secrets.
 */
@Profile({"local", "test"})
@RestController
@RequestMapping("/simulator/v1/_security")
class SimulatorSecurityDiagnosticController {

    private final SimulatorServiceIdentityFactory identityFactory;

    SimulatorSecurityDiagnosticController(SimulatorServiceIdentityFactory identityFactory) {
        this.identityFactory = identityFactory;
    }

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