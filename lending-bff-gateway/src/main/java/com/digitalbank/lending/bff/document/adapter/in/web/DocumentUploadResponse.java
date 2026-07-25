package com.digitalbank.lending.bff.document.adapter.in.web;

import com.digitalbank.lending.bff.document.application.DocumentUploadResult;
import java.time.Instant;

/**
 * Public response contract for POST /api/v1/documents.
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
