package com.digitalbank.lending.simulator.journal;

/**
 * Result of resetting the Simulator call journal.
 *
 * <p>This record is returned after journal entries are deleted by the journal
 * reset operation.
 *
 * <p>The result only reports how many journal records were deleted. It does not
 * mean that provider state, seed data, fault profile state, Saga state, Outbox
 * records, or DLQ records were reset.
 *
 * @param deletedRecords the number of journal records deleted by the reset operation
 */
public record SimulatorCallJournalResetResult(
        long deletedRecords
) {
}