package com.digitalbank.lending.simulator.fault;

/**
 * Result of updating the Simulator fault profile.
 *
 * <p>This record is returned when the active fault profile is set or reset.
 * It tells the caller which profile is active after the operation and whether
 * the stored state was changed.
 *
 * <p>{@code changed} is {@code true} when the requested profile is different
 * from the previously active profile. It is {@code false} when the operation
 * is idempotent and the active profile already has the requested value.
 *
 * @param activeProfile the active fault profile after the update
 * @param changed whether the stored fault profile state was changed
 */
public record SimulatorFaultProfileUpdateResult(
        SimulatorFaultProfile activeProfile,
        boolean changed
) {
}
