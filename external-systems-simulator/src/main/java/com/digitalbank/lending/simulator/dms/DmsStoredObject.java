package com.digitalbank.lending.simulator.dms;

import java.time.Instant;

public record DmsStoredObject(
        String documentReference,
        long sizeBytes,
        String checksumSha256,
        Instant storedAt
) {
}
