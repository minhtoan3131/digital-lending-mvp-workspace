package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * Carries one validated document upload into the application use case.
 *
 * <p>The owner number comes from the verified Customer JWT, not from a public
 * multipart field. The original file name is metadata only and must never be
 * used as a storage path. Content is supplied lazily to avoid creating a
 * second in-memory copy of the whole file.</p>
 *
 * @param ownerCustomerNo verified customer number that owns the document
 * @param documentType canonical document type accepted by the BFF
 * @param originalFileName sanitized base file name used only as metadata
 * @param contentType normalized declared media type
 * @param sizeBytes multipart content size used for limits and provider validation
 * @param contentSource lazy source of the document content
 * @param correlationId correlation ID propagated through the upload flow
 * @param requestTime time captured when the BFF accepted the request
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
