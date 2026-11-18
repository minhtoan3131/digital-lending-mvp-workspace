package com.digitalbank.lending.simulator.journal;

import com.digitalbank.lending.simulator.platform.persistence.journal.SimulatorCallJournalStore;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records provider calls in the durable journal. It creates the entry ID and the time (from
 * {@link Clock}) and delegates saving to {@link SimulatorCallJournalStore}. It does not decide
 * provider behavior.
 */
@Service
public class SimulatorCallJournalWriter {

    private final SimulatorCallJournalStore store;
    private final Clock clock;

    public SimulatorCallJournalWriter(
            SimulatorCallJournalStore store,
            Clock clock
    ) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * The store sanitizes the detail before saving.
     */
    @Transactional
    public SimulatorCallJournalEntry record(SimulatorCallJournalWriteCommand command) {
        return store.append(
                UUID.randomUUID(),
                command,
                Instant.now(clock)
        );
    }
}