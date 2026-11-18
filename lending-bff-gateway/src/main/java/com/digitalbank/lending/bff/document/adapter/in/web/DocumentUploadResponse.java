package com.digitalbank.lending.bff.document.adapter.in.web;

import com.digitalbank.lending.bff.document.application.DocumentUploadResult;
import java.time.Instant;

/**
 * Public response of {@code POST /api/v1/documents}. It hides the DMS provider response model.
 */
public record DocumentUploadResponse(Data data, Meta meta) {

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
     * {@code documentId} is the DMS reference. {@code originalFileName} is sanitized. {@code
     * checksumSha256} is
     * lowercase and calculated by DMS.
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

    public record Meta(
            String correlationId,
            Instant timestamp
    ) {
    }
}
