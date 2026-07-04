package com.digitalbank.lending.simulator.seed;

import com.digitalbank.lending.simulator.platform.persistence.seed.SimulatorSeedRecordStore;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service that runs the Simulator seed foundation.
 *
 * <p>This service applies one technical base seed:
 * {@code BASE_SIMULATOR_SEED_V1}. The seed is recorded in the
 * {@code simulator_seed_record} table.
 *
 * <p>The seed operation is idempotent. Running it many times must not create
 * duplicate seed records. The first run inserts the seed record. Later runs
 * skip it and return a skipped result.
 *
 * <p>This service does not seed provider fixture data. It does not create CRM
 * data, Core data, DMS metadata, fault profiles, call journal records, loan
 * application data, or Saga state.
 */
@Service
public class SimulatorSeedService {

    /**
     * Name of the base technical Simulator seed.
     */
    public static final String BASE_SEED_NAME = "BASE_SIMULATOR_SEED_V1";

    private static final String BASE_SEED_DESCRIPTION = "Base Simulator seed foundation";

    private final SimulatorSeedRecordStore seedRecordStore;
    private final Clock clock;

    /**
     * Creates the Simulator seed service.
     *
     * @param seedRecordStore the store used to record applied seeds
     * @param clock the clock used to create the seed applied time
     */
    public SimulatorSeedService(
            SimulatorSeedRecordStore seedRecordStore,
            Clock clock
    ) {
        this.seedRecordStore = seedRecordStore;
        this.clock = clock;
    }

    /**
     * Runs the base Simulator seed.
     *
     * <p>The method runs in a transaction so the seed record is saved as one
     * database operation.
     *
     * <p>If the base seed was not applied before, this method saves a new seed
     * record and returns {@code insertedRecords = 1}.
     *
     * <p>If the base seed already exists, this method does not save a new
     * record and returns {@code skippedRecords = 1}.
     *
     * @return the seed result for this run
     */
    @Transactional
    public SimulatorSeedResult seed() {
        boolean inserted = seedRecordStore.recordIfMissing(
                BASE_SEED_NAME,
                BASE_SEED_DESCRIPTION,
                Instant.now(clock)
        );

        if (inserted) {
            return new SimulatorSeedResult(1, 0);
        }

        return new SimulatorSeedResult(0, 1);
    }
}