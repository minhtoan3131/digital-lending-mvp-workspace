package com.digitalbank.lending.simulator.fault;

/**
 * Scenario and fault profiles. The active profile is stored durably and set by the admin
 * command. A provider applies only the profiles of its own capability.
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
    FEE_DECLINED("Fee service declines new fee collections."),
    FEE_UNAVAILABLE("Fee service is unavailable."),
    CORE_UNKNOWN_OUTCOME("Core disbursement outcome is unknown."),
    CORE_REJECTED("Core rejects new transfers for good.");

    private final String description;

    SimulatorFaultProfile(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    /**
     * Parses a profile name, ignoring case and surrounding spaces.
     *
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
