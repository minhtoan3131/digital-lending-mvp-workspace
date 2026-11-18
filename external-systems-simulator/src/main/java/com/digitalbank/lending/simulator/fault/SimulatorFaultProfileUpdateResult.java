package com.digitalbank.lending.simulator.fault;

/**
 * Result of setting or resetting the profile. {@code changed} is false when the requested
 * profile was already active.
 */
public record SimulatorFaultProfileUpdateResult(
        SimulatorFaultProfile activeProfile,
        boolean changed
) {
}
