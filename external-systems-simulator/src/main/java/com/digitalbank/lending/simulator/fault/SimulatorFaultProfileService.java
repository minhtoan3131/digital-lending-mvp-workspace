package com.digitalbank.lending.simulator.fault;

import com.digitalbank.lending.simulator.platform.persistence.fault.SimulatorFaultProfileStore;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing the active Simulator fault profile.
 *
 * <p>This service is the main application entry point for the fault profile
 * capability. It supports three operations:
 *
 * <ul>
 *     <li>show the current active profile</li>
 *     <li>set a new active profile</li>
 *     <li>reset the active profile to {@link SimulatorFaultProfile#NONE}</li>
 * </ul>
 *
 * <p>The service validates profile names, gets the current time from the
 * configured {@link Clock}, and delegates database access to
 * {@link SimulatorFaultProfileStore}.
 *
 * <p>In the foundation phase, this service only changes the stored active
 * profile state. It does not make any provider return errors and does not
 * execute fault injection behavior by itself.
 */
@Service
public class SimulatorFaultProfileService {

    private final SimulatorFaultProfileStore store;
    private final Clock clock;

    /**
     * Creates the fault profile service.
     *
     * @param store the persistence store for the active fault profile
     * @param clock the clock used to create stable update timestamps
     */
    public SimulatorFaultProfileService(
            SimulatorFaultProfileStore store,
            Clock clock
    ) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Shows the current active fault profile.
     *
     * @return the current fault profile state
     */
    @Transactional(readOnly = true)
    public SimulatorFaultProfileState show() {
        return store.current();
    }

    /**
     * Sets the active fault profile.
     *
     * <p>The profile name is parsed in a case-insensitive way. Blank or
     * unsupported names are rejected.
     *
     * @param profileName the requested fault profile name
     * @return the update result
     * @throws IllegalArgumentException when the profile name is blank or unsupported
     */
    @Transactional
    public SimulatorFaultProfileUpdateResult set(String profileName) {
        SimulatorFaultProfile profile = SimulatorFaultProfile.fromName(profileName);
        return store.update(profile, Instant.now(clock));
    }

    /**
     * Resets the active fault profile to {@link SimulatorFaultProfile#NONE}.
     *
     * @return the update result
     */
    @Transactional
    public SimulatorFaultProfileUpdateResult reset() {
        return store.update(SimulatorFaultProfile.NONE, Instant.now(clock));
    }
}