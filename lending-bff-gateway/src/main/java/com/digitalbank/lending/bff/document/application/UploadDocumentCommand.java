package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * One validated document upload. The owner comes from the verified Customer JWT, not from the
 * request.
 * The original file name is metadata only and must never be used as a storage path. The content is
 * read
 * lazily, so there is no second copy in memory.
 */
public record UploadDocumentCommand(
        String ownerCustomerNo,
        DocumentType documentType,
        String originalFileName,
        String contentType,
        long sizeBytes,
        DocumentContentSource contentSource,
        String correlationId,
        Instant requestTime
) {

    public UploadDocumentCommand {
        if (ownerCustomerNo == null || ownerCustomerNo.isBlank()) {
            throw new IllegalArgumentException(
                    "ownerCustomerNo must not be blank"
            );
        }
        if (ownerCustomerNo.length() > 64) {
            throw new IllegalArgumentException(
                    "ownerCustomerNo must not be longer than 64 characters"
            );
        }
        if (documentType == null) {
            throw new IllegalArgumentException(
                    "documentType must not be null"
            );
        }
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new IllegalArgumentException(
                    "originalFileName must not be blank"
            );
        }
        if (originalFileName.length() > 255
                || originalFileName.chars()
                .anyMatch(character -> character < 32)) {
            throw new IllegalArgumentException(
                    "originalFileName is invalid"
            );
        }
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException(
                    "contentType must not be blank"
            );
        }
        if (!DocumentUploadConstraints
                .isAllowedContentType(contentType)) {
            throw new IllegalArgumentException(
                    "contentType is not supported"
            );
        }
        if (sizeBytes <= 0
                || sizeBytes > DocumentUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(
                    "sizeBytes is outside the allowed range"
            );
        }
        if (contentSource == null) {
            throw new IllegalArgumentException(
                    "contentSource must not be null"
            );
        }
        if (correlationId == null || correlationId.isBlank()) {
            throw new IllegalArgumentException(
                    "correlationId must not be blank"
            );
        }
        if (requestTime == null) {
            throw new IllegalArgumentException(
                    "requestTime must not be null"
            );
        }
    }
}
