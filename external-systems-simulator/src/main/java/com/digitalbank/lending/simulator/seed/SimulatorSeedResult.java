package com.digitalbank.lending.simulator.seed;

/**
 * Result of a seed run: records inserted and records skipped (already applied).
 */
public record SimulatorSeedResult(
        int insertedRecords,
        int skippedRecords
) {
}