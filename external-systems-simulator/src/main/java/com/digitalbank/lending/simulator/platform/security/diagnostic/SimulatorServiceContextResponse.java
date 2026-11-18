package com.digitalbank.lending.simulator.platform.security.diagnostic;

import java.util.List;

/**
 * Diagnostic response: the trusted caller, its scopes and whether REST and gRPC security are
 * ready. It never contains tokens, claims, secrets or customer data.
 */
public record SimulatorServiceContextResponse(
        String authorizedParty,
        List<String> scopes,
        boolean restSecurityReady,
        boolean grpcSecurityPrepared
) {
}