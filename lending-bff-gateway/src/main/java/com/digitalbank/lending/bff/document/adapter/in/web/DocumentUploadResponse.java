package com.digitalbank.lending.bff.document.adapter.in.web;

import com.digitalbank.lending.bff.document.application.DocumentUploadResult;
import java.time.Instant;

/**
 * Public response contract for {@code POST /api/v1/documents}.
 *
 * <p>This type is built from the application result and does not expose the
 * DMS provider response model.</p>
 *
 * @param data confirmed document data
 * @param meta request tracing metadata
 */
public record DocumentUploadResponse(Data data, Meta meta) {

    /**
     * Maps an application result to the public HTTP response.
     *
     * @param result confirmed application upload result
     * @return public document upload response
     */
    static DocumentUploadResponse from(DocumentUploadResult result) {
        return new DocumentUploadResponse(
                new Data(
                        result.documentId(),
                        result.documentType().name(),
                        result.originalFileName(),
                        result.contentType(),
                        result.sizeBytes(),
                        result.checksumSha256(),
                        result.uploadedAt()
                ),
                new Meta(result.correlationId(), result.timestamp())
        );
    }

    /**
     * Contains document metadata confirmed by the upload flow.
     *
     * @param documentId public document identifier mapped from the DMS reference
     * @param documentType accepted document type
     * @param originalFileName sanitized original file name
     * @param contentType normalized media type
     * @param sizeBytes number of bytes confirmed by DMS
     * @param checksumSha256 lowercase SHA-256 checksum calculated by DMS
     * @param uploadedAt time at which DMS stored the document
     */
    public record Data(
            String documentId,
            String documentType,
            String originalFileName,
            String contentType,
            long sizeBytes,
            String checksumSha256,
            Instant uploadedAt
    ) {
    }

    /**
     * Contains metadata used to trace the request.
     *
     * @param correlationId correlation ID used throughout the upload flow
     * @param timestamp time captured when the BFF accepted the request
     */
    public record Meta(
            String correlationId,
            Instant timestamp
    ) {
    }
}
