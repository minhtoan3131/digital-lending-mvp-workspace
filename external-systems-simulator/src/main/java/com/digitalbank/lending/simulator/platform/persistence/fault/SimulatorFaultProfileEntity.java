package com.digitalbank.lending.simulator.platform.persistence.fault;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * JPA entity of table {@code simulator_fault_profile}: one durable active profile for the
 * whole Simulator.
 */
@Entity
@Table(name = "simulator_fault_profile")
class SimulatorFaultProfileEntity {

    static final String ACTIVE_KEY = "ACTIVE";

    @Id
    @Column(name = "profile_key", nullable = false, length = 32)
    private String profileKey;

    @Column(name = "active_profile", nullable = false, length = 64)
    private String activeProfile;

    @Column(name = "description", nullable = false, length = 256)
    private String description;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SimulatorFaultProfileEntity() {
        // Required by JPA.
    }

    SimulatorFaultProfile activeProfile() {
        return SimulatorFaultProfile.valueOf(activeProfile);
    }

    /**
     * Always refreshes name, description and time. Returns true only when the profile value
     * changed.
     *
     * @throws IllegalArgumentException when an argument is null
     */
    boolean changeTo(SimulatorFaultProfile profile, Instant changedAt) {
        if (profile == null) {
            throw new IllegalArgumentException("profile must not be null");
        }
        if (changedAt == null) {
            throw new IllegalArgumentException("changedAt must not be null");
        }

        boolean changed = !profile.name().equals(this.activeProfile);

        this.activeProfile = profile.name();
        this.description = profile.description();
        this.updatedAt = changedAt;

        return changed;
    }

    SimulatorFaultProfileState toState() {
        return new SimulatorFaultProfileState(
                SimulatorFaultProfile.valueOf(activeProfile),
                description,
                updatedAt
        );
    }
}
