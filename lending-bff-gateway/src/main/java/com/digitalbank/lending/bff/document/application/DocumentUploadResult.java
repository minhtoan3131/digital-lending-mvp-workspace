package com.digitalbank.lending.bff.document.application;

import java.time.Instant;

/**
 * Contains the complete application result used to build the public response.
 *
 * <p>Authoritative storage fields come from {@link StoredDocument}. Request
 * fields such as document type, original file name, correlation ID, and request
 * time are preserved from {@link UploadDocumentCommand}. This type does not
 * expose DMS wire models to the web adapter.</p>
 *
 * @param documentId validated document identifier returned by storage
 * @param documentType document type accepted from the request
 * @param originalFileName sanitized original file name
 * @param contentType normalized media type
 * @param sizeBytes number of bytes confirmed by storage
 * @param checksumSha256 lowercase SHA-256 checksum confirmed by storage
 * @param uploadedAt time at which storage confirmed the document
 * @param correlationId correlation ID for the request
 * @param timestamp time captured when the request was accepted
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
