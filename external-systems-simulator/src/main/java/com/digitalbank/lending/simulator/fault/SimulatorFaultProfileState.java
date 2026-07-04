package com.digitalbank.lending.simulator.fault;

import java.time.Instant;

/**
 * Current Simulator fault profile state.
 *
 * <p>This record represents the active fault profile stored in
 * {@code simulator_fault_profile}. It is the read model returned by the fault
 * profile service when showing, setting, or resetting the profile.
 *
 * <p>In the foundation phase, this state only records which profile is active.
 * It does not execute provider behavior and does not make any provider return
 * errors by itself.
 *
 * @param activeProfile the currently active Simulator fault profile
 * @param description the human-readable description of the active profile
 * @param updatedAt the time when the active profile was last updated
 */
public record SimulatorFaultProfileState(
        SimulatorFaultProfile activeProfile,
        String description,
        Instant updatedAt
) {
}
