package com.digitalbank.lending.simulator.platform.persistence.probe;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a small technical record used to prove Simulator persistence.
 *
 * <p>This record is used only by the persistence foundation probe. It helps
 * tests prove that Simulator can save and read data through PostgreSQL, JPA,
 * and transaction boundaries.
 *
 * <p>This is not a provider fixture, fault profile, call journal, DMS
 * metadata record, Fee transaction, Core transaction, or Saga business state.
 *
 * @param id the probe identifier
 * @param name the probe name
 * @param createdAt the time when the probe was created
 */
record SimulatorPersistenceProbe(
        UUID id,
        String name,
        Instant createdAt
) {
}