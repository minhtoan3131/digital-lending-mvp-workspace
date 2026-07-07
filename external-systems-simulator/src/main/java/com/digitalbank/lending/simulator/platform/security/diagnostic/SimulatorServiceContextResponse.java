package com.digitalbank.lending.simulator.platform.security.diagnostic;

import java.util.List;

/**
 * Response for the Simulator service context diagnostic endpoint.
 *
 * <p>This response helps local tests and demo checks see that Simulator REST
 * security is working.
 *
 * <p>It shows the trusted service caller, the granted scopes, and the readiness
 * status of the REST and gRPC security foundation.
 *
 * <p>This response must not contain the raw token, Authorization header, JWT
 * claims, client secret, or customer data.
 *
 * @param authorizedParty the trusted service client ID
 * @param scopes the simulator scopes from the Service Token
 * @param restSecurityReady true when REST security is ready
 * @param grpcSecurityPrepared true when gRPC security helper is prepared
 */
public record SimulatorServiceContextResponse(
        String authorizedParty,
        List<String> scopes,
        boolean restSecurityReady,
        boolean grpcSecurityPrepared
) {
}