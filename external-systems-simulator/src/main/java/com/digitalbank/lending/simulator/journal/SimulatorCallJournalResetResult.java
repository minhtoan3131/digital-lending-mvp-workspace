package com.digitalbank.lending.simulator.journal;

/**
 * Result of a journal reset: the number of deleted records. Other Simulator state is not
 * reset.
 */
public record SimulatorCallJournalResetResult(
        long deletedRecords
) {
}