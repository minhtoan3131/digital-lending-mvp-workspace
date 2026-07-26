package com.digitalbank.lending.simulator.dms;

import java.time.Instant;

/**
 * Defines the successful DMS provider upload response sent to the BFF.
 *
 * <p>The response contains only provider-authoritative storage data and never
 * exposes an internal filesystem path.</p>
 */
public record DmsUploadResponse(
        String documentReference,
        String storageStatus,
        String checksumSha256,
        long sizeBytes,
        Instant storedAt
) {

    static DmsUploadResponse from(DmsStoredObject storedObject) {
        return new DmsUploadResponse(
                storedObject.documentReference(),
                "STORED",
                storedObject.checksumSha256(),
                storedObject.sizeBytes(),
                storedObject.storedAt()
        );
    }
}
