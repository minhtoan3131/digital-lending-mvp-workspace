package com.digitalbank.lending.simulator.platform.persistence.fault;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * JPA entity for the Simulator active fault profile.
 *
 * <p>This entity maps the technical table {@code simulator_fault_profile}.
 * The table stores one durable active fault profile for the whole Simulator.
 *
 * <p>In the foundation phase, the entity only persists the selected profile.
 * It does not execute provider behavior and does not make any provider return
 * errors by itself.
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
     * Changes the active fault profile.
     *
     * <p>The method always refreshes the stored profile name, description, and
     * update time. The returned value only indicates whether the requested
     * profile is different from the previously active profile.
     *
     * @param profile the new active fault profile
     * @param changedAt the update time
     * @return {@code true} when the profile value changed, otherwise {@code false}
     * @throws IllegalArgumentException when {@code profile} or {@code changedAt} is null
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

    /**
     * Converts this entity to the fault profile state read model.
     *
     * @return the current fault profile state
     */
    SimulatorFaultProfileState toState() {
        return new SimulatorFaultProfileState(
                SimulatorFaultProfile.valueOf(activeProfile),
                description,
                updatedAt
        );
    }
}
