package com.digitalbank.lending.simulator.dms;

import java.time.Instant;


/**
 * Represents the authoritative result of a completed DMS storage operation.
 *
 * <p>The result is returned only after the final binary exists and the
 * metadata and success journal transaction has committed.</p>
 */
public record DmsStoredObject(
        String documentReference,
        long sizeBytes,
        String checksumSha256,
        Instant storedAt
) {
}
