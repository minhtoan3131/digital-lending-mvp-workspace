package com.digitalbank.lending.simulator.seed;

import com.digitalbank.lending.simulator.platform.persistence.seed.SimulatorSeedRecordStore;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies the base technical seed {@code BASE_SIMULATOR_SEED_V1}, recorded in
 * {@code simulator_seed_record}. It is idempotent: the first run inserts, later runs skip. It
 * seeds no provider data.
 */
@Service
public class SimulatorSeedService {

    public static final String BASE_SEED_NAME = "BASE_SIMULATOR_SEED_V1";

    private static final String BASE_SEED_DESCRIPTION = "Base Simulator seed foundation";

    private final SimulatorSeedRecordStore seedRecordStore;
    private final Clock clock;

    public SimulatorSeedService(
            SimulatorSeedRecordStore seedRecordStore,
            Clock clock
    ) {
        this.seedRecordStore = seedRecordStore;
        this.clock = clock;
    }

    /**
     * Runs in one transaction. Returns {@code insertedRecords = 1} on the first run and
     * {@code skippedRecords = 1} after that.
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