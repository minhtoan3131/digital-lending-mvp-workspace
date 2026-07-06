package com.digitalbank.lending.simulator.journal;

import com.digitalbank.lending.simulator.platform.persistence.journal.SimulatorCallJournalStore;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for writing Simulator call journal entries.
 *
 * <p>This writer is intended to be used by provider implementations that will
 * be added later. After a provider handles one logical call, it can use this
 * writer to record the call in the durable journal.
 *
 * <p>The writer creates the journal entry ID, gets the recorded time from the
 * configured {@link Clock}, and delegates persistence to
 * {@link SimulatorCallJournalStore}.
 *
 * <p>This class only records journal evidence. It does not decide provider
 * behavior, execute fault logic, perform retries, or update provider state.
 */
@Service
public class SimulatorCallJournalWriter {

    private final SimulatorCallJournalStore store;
    private final Clock clock;

    /**
     * Creates the call journal writer.
     *
     * @param store the persistence store for journal records
     * @param clock the clock used to create stable recorded timestamps
     */
    public SimulatorCallJournalWriter(
            SimulatorCallJournalStore store,
            Clock clock
    ) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Records one logical provider call in the journal.
     *
     * <p>The detail value inside the command is sanitized by the persistence
     * store before it is saved.
     *
     * @param command the journal write command
     * @return the persisted journal entry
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