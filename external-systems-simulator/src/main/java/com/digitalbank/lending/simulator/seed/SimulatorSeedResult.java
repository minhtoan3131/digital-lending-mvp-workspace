package com.digitalbank.lending.simulator.seed;

/**
 * Result of a Simulator seed run.
 *
 * <p>The result tells the caller how many seed records were inserted and how
 * many seed records were skipped because they were already applied.
 *
 * <p>This record is used by the seed foundation only. It does not contain
 * provider fixture data, CRM data, Core data, DMS metadata, fault profile,
 * call journal, loan application data, or Saga state.
 *
 * @param insertedRecords the number of new seed records saved in this run
 * @param skippedRecords the number of seed records skipped in this run
 */
public record SimulatorSeedResult(
        int insertedRecords,
        int skippedRecords
) {
}