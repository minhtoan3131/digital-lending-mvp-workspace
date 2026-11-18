package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * Result used to build the public response. Storage fields come from {@link StoredDocument}.
 * Request
 * fields come from {@link UploadDocumentCommand}.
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
