package com.digitalbank.lending.simulator.fault;

/**
 * Supported Simulator scenario and fault profiles.
 *
 * <p>The active profile is stored durably and selected through the Simulator
 * admin command. A provider applies only the profiles that belong to its own
 * capability. Profiles without an implemented effect remain controlled state
 * until their work package is completed.</p>
 */
public enum SimulatorFaultProfile {

    NONE("No simulator fault profile is active."),
    AML_HARD_HIT("AML screening returns a deterministic hard hit."),
    CIC_TIMEOUT("CIC holds the request until the client deadline expires."),
    RULE_REJECT("Rule Engine returns a deterministic reject decision."),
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
