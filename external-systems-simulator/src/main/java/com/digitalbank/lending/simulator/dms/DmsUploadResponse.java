package com.digitalbank.lending.simulator.dms;

import java.time.Instant;

/**
 * Successful upload response. It never exposes a filesystem path.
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
