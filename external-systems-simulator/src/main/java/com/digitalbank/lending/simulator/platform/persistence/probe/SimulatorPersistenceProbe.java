package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.time.Instant;
import java.util.UUID;

/**
 * Small technical record to prove that persistence works (PostgreSQL, JPA, transactions).
 * It is not provider data.
 */
record SimulatorPersistenceProbe(
        UUID id,
        String name,
        Instant createdAt
) {
}