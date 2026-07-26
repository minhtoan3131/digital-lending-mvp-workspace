package com.digitalbank.lending.simulator.dms;

import java.time.Instant;

/**
 * Represents the canonical DMS metadata stored in the Simulator database.
 *
 * <p>The binary content is not stored in this record or in the database.
 * {@code storageKey} identifies the final binary under the configured DMS
 * storage root. Size and checksum are calculated from the bytes actually
 * written by the filesystem storage component.</p>
 */
public record DmsObjectMetadata(
        String documentReference,
        String ownerCustomerNo,
        DmsDocumentType documentType,
        String originalFileName,
        String contentType,
        long sizeBytes,
        String checksumSha256,
        String storageKey,
        Instant storedAt
) {
    public DmsObjectMetadata {
        if (documentReference == null || documentReference.isBlank()) {
            throw new IllegalArgumentException("documentReference must not be blank");
        }
        if (documentReference.length() > 64) {
            throw new IllegalArgumentException("documentReference must not be longer than 64 characters");
        }
        if (ownerCustomerNo == null || ownerCustomerNo.isBlank()) {
            throw new IllegalArgumentException("ownerCustomerNo must not be blank");
        }
        if (documentType == null) {
            throw new IllegalArgumentException("documentType must not be null");
        }
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new IllegalArgumentException("originalFileName must not be blank");
        }
        if (!DmsUploadConstraints.isAllowedContentType(contentType)) {
            throw new IllegalArgumentException("contentType is not supported");
        }
        if (sizeBytes <= 0 || sizeBytes > DmsUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("sizeBytes is outside the allowed range");
        }
        if (checksumSha256 == null || !checksumSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("checksumSha256 must be a lowercase SHA-256 value");
        }
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("storageKey must not be blank");
        }
        if (storedAt == null) {
            throw new IllegalArgumentException("storedAt must not be null");
        }
    }
}
