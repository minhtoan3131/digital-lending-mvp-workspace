package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * Represents authoritative data confirmed by document storage.
 *
 * <p>The application uses this data only after the storage adapter has
 * validated the provider response. The provider reference becomes the public
 * document ID.</p>
 *
 * @param documentId validated provider document reference
 * @param checksumSha256 lowercase SHA-256 checksum calculated by storage
 * @param sizeBytes number of bytes confirmed by storage
 * @param storedAt time at which storage confirmed the document
 */
public record StoredDocument(
        String documentId,
        String checksumSha256,
        long sizeBytes,
        Instant storedAt
) {

    public StoredDocument {
        if (documentId == null
                || documentId.isBlank()
                || documentId.length() > 64) {
            throw new IllegalArgumentException("documentId is invalid");
        }
        if (checksumSha256 == null
                || !checksumSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("checksumSha256 is invalid");
        }
        if (sizeBytes <= 0
                || sizeBytes > DocumentUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("sizeBytes is invalid");
        }
        if (storedAt == null) {
            throw new IllegalArgumentException("storedAt must not be null");
        }
    }
}
