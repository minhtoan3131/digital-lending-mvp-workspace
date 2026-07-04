package com.digitalbank.lending.simulator.fault;

/**
 * Supported Simulator fault profiles.
 *
 * <p>A fault profile represents the active fault scenario selected for the
 * Simulator. In the foundation phase, the profile is only a controlled state
 * value. It is persisted and can be changed by the Simulator admin command.
 *
 * <p>This enum does not execute fault behavior by itself. It does not make
 * CRM, Core, DMS, AML, CIC, eKYC, Rule, or Fee return errors. Provider-specific
 * behavior will be added later when the corresponding provider endpoints and
 * fault decision logic are implemented.
 */
public enum SimulatorFaultProfile {

    NONE("No simulator fault profile is active."),
    CRM_UNAVAILABLE("CRM is unavailable."),
    CORE_BALANCE_UNAVAILABLE("Core balance is unavailable."),
    DMS_UNAVAILABLE("DMS is unavailable."),
    UNDERWRITING_PROVIDER_UNAVAILABLE("Underwriting provider is unavailable."),
    FEE_UNAVAILABLE("Fee service is unavailable."),
    CORE_UNKNOWN_OUTCOME("Core disbursement outcome is unknown.");

    private final String description;

    SimulatorFaultProfile(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    /**
     * Parses a fault profile name from command or persisted input.
     *
     * <p>The parsing is case-insensitive and trims surrounding whitespace.
     * Blank values and unsupported profile names are rejected.
     *
     * @param value the input profile name
     * @return the matching fault profile
     * @throws IllegalArgumentException when the value is blank or unsupported
     */
    public static SimulatorFaultProfile fromName(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("fault profile must not be blank");
        }

        try {
            return SimulatorFaultProfile.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported fault profile");
        }
    }
}
