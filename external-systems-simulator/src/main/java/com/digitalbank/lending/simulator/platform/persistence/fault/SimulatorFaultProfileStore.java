package com.digitalbank.lending.simulator.platform.persistence.fault;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileUpdateResult;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Persistence boundary of the active fault profile. It uses one global row with ID
 * {@code ACTIVE}, created by the Flyway migration.
 */
@Component
public class SimulatorFaultProfileStore {

    private final SimulatorFaultProfileJpaRepository repository;

    public SimulatorFaultProfileStore(SimulatorFaultProfileJpaRepository repository) {
        this.repository = repository;
    }

    public SimulatorFaultProfileState current() {
        return activeEntity().toState();
    }

    /**
     * Idempotent: the row is refreshed even if the profile is already active, and the result
     * has {@code changed = false}.
     */
    public SimulatorFaultProfileUpdateResult update(SimulatorFaultProfile profile, Instant updatedAt) {
        SimulatorFaultProfileEntity entity = activeEntity();
        boolean changed = entity.changeTo(profile, updatedAt);
        repository.saveAndFlush(entity);

        return new SimulatorFaultProfileUpdateResult(profile, changed);
    }

    /**
     * @throws IllegalStateException when the migration-created row is missing
     */
    private SimulatorFaultProfileEntity activeEntity() {
        return repository.findById(SimulatorFaultProfileEntity.ACTIVE_KEY)
                .orElseThrow(() -> new IllegalStateException("Active fault profile record is missing"));
    }
}