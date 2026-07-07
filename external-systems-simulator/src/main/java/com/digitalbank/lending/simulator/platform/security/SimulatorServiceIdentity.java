package com.digitalbank.lending.simulator.platform.security;

import java.util.List;

/**
 * Service identity accepted by the Simulator security boundary.
 *
 * <p>This record represents the trusted service caller after a Service Token
 * has been validated.
 *
 * <p>The Simulator uses this identity to know which service is calling it and
 * which simulator scopes were granted to that service.
 *
 * <p>This record must not contain the raw JWT, Authorization header, token
 * payload, client secret, or any customer identity data.
 *
 * @param authorizedParty the trusted service client ID, such as {@code lending-bff-gateway} or {@code lending-saga-orchestrator}
 * @param scopes the simulator scopes granted to the service caller
 */
public record SimulatorServiceIdentity(
        String authorizedParty,
        List<String> scopes
) {
}