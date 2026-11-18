package com.digitalbank.lending.simulator.fault;

import java.time.Instant;

/**
 * Active fault profile read from {@code simulator_fault_profile}.
 */
public record SimulatorFaultProfileState(
        SimulatorFaultProfile activeProfile,
        String description,
        Instant updatedAt
) {
}
