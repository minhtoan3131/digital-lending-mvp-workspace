package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * Contains the data needed to build the public upload response.
 */
public record DocumentUploadResult(
        String documentId,
        DocumentType documentType,
        String originalFileName,
        String contentType,
        long sizeBytes,
        String checksumSha256,
        Instant uploadedAt,
        String correlationId,
        Instant timestamp
) {
}
