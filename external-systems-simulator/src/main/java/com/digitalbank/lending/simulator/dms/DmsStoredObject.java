package com.digitalbank.lending.simulator.dms;

import java.time.Instant;


/**
 * Result of a completed upload. It is returned only after the binary exists and the
 * metadata and journal have committed.
 */
public record DmsStoredObject(
        String documentReference,
        long sizeBytes,
        String checksumSha256,
        Instant storedAt
) {
}
