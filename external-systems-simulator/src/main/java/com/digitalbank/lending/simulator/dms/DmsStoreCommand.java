package com.digitalbank.lending.simulator.dms;

import java.util.UUID;

/**
 * Carries validated provider upload data into the DMS storage workflow.
 *
 * <p>The declared size comes from multipart metadata and is checked again
 * against the number of bytes actually read. The content source keeps the
 * storage workflow independent from Spring's {@code MultipartFile} type.</p>
 *
 * <p>The owner customer number is supplied by the trusted BFF provider request,
 * not by the public customer upload contract.</p>
 */
public record DmsStoreCommand(
        UUID correlationId,
        String ownerCustomerNo,
        DmsDocumentType documentType,
        String originalFileName,
        String contentType,
        long declaredSizeBytes,
        DmsContentSource contentSource
) {
    public DmsStoreCommand {
        if (correlationId == null) {
            throw new IllegalArgumentException("correlationId must not be null");
        }
        if (ownerCustomerNo == null || ownerCustomerNo.isBlank()) {
            throw new IllegalArgumentException("ownerCustomerNo must not be blank");
        }
        if (ownerCustomerNo.length() > 64) {
            throw new IllegalArgumentException(
                    "ownerCustomerNo must not be longer than 64 characters"
            );
        }
        if (documentType == null) {
            throw new IllegalArgumentException("documentType must not be null");
        }
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new IllegalArgumentException("originalFileName must not be blank");
        }
        if (originalFileName.length() > 255) {
            throw new IllegalArgumentException(
                    "originalFileName must not be longer than 255 characters"
            );
        }
        if (originalFileName.chars().anyMatch(character -> character < 32)) {
            throw new IllegalArgumentException(
                    "originalFileName must not contain control characters"
            );
        }
        if (!DmsUploadConstraints.isAllowedContentType(contentType)) {
            throw new IllegalArgumentException("contentType is not supported");
        }
        if (declaredSizeBytes <= 0) {
            throw new IllegalArgumentException("declaredSizeBytes must be positive");
        }
        if (declaredSizeBytes > DmsUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(
                    "declaredSizeBytes exceeds the allowed limit"
            );
        }
        if (contentSource == null) {
            throw new IllegalArgumentException("contentSource must not be null");
        }
    }
}
