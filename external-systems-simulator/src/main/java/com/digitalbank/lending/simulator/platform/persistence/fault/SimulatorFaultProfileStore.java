package com.digitalbank.lending.simulator.platform.persistence.fault;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileUpdateResult;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Persistence store for the active Simulator fault profile.
 *
 * <p>This store is the persistence boundary used by the fault profile service.
 * It hides JPA details from the fault profile capability and exposes simple
 * operations to read or update the active profile.
 *
 * <p>The store works with one global active profile row identified by
 * {@code ACTIVE}. That row is created by the Flyway migration.
 *
 * <p>This class only reads and writes the selected profile. It does not decide
 * how providers should fail and does not execute any provider fault behavior.
 */
@Component
public class SimulatorFaultProfileStore {

    private final SimulatorFaultProfileJpaRepository repository;

    /**
     * Creates the fault profile store.
     *
     * @param repository the JPA repository for fault profile persistence
     */
    public SimulatorFaultProfileStore(SimulatorFaultProfileJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Reads the current active fault profile.
     *
     * @return the current fault profile state
     */
    public SimulatorFaultProfileState current() {
        return activeEntity().toState();
    }

    /**
     * Updates the active fault profile.
     *
     * <p>The update is idempotent. If the requested profile is already active,
     * the stored row is still refreshed, but the result returns
     * {@code changed = false}.
     *
     * @param profile the requested active profile
     * @param updatedAt the update time
     * @return the update result with the active profile and change flag
     */
    public SimulatorFaultProfileUpdateResult update(SimulatorFaultProfile profile, Instant updatedAt) {
        SimulatorFaultProfileEntity entity = activeEntity();
        boolean changed = entity.changeTo(profile, updatedAt);
        repository.saveAndFlush(entity);

        return new SimulatorFaultProfileUpdateResult(profile, changed);
    }

    /**
     * Loads the single active fault profile row.
     *
     * @return the active fault profile entity
     * @throws IllegalStateException when the migration-created active row is missing
     */
    private SimulatorFaultProfileEntity activeEntity() {
        return repository.findById(SimulatorFaultProfileEntity.ACTIVE_KEY)
                .orElseThrow(() -> new IllegalStateException("Active fault profile record is missing"));
    }
}