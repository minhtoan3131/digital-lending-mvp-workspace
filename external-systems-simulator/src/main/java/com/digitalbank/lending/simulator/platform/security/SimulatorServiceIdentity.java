package com.digitalbank.lending.simulator.platform.security;

import java.util.List;

/**
 * Trusted service caller after Service Token validation: its client ID and granted simulator
 * scopes. It never holds the raw JWT, secrets or customer data.
 */
public record SimulatorServiceIdentity(
        String authorizedParty,
        List<String> scopes
) {
}