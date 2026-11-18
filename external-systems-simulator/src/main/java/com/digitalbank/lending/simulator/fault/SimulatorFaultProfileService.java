package com.digitalbank.lending.simulator.fault;

import com.digitalbank.lending.simulator.platform.persistence.fault.SimulatorFaultProfileStore;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shows, sets or resets the active fault profile. It only changes the stored state.
 * Providers apply the effect themselves.
 */
@Service
public class SimulatorFaultProfileService {

    private final SimulatorFaultProfileStore store;
    private final Clock clock;

    public SimulatorFaultProfileService(
            SimulatorFaultProfileStore store,
            Clock clock
    ) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SimulatorFaultProfileState show() {
        return store.current();
    }

    /**
     * @throws IllegalArgumentException when the profile name is blank or unsupported
     */
    @Transactional
    public SimulatorFaultProfileUpdateResult set(String profileName) {
        SimulatorFaultProfile profile = SimulatorFaultProfile.fromName(profileName);
        return store.update(profile, Instant.now(clock));
    }

    @Transactional
    public SimulatorFaultProfileUpdateResult reset() {
        return store.update(SimulatorFaultProfile.NONE, Instant.now(clock));
    }
}