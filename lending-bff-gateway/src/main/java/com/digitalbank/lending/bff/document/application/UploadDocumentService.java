package com.digitalbank.lending.bff.document.application;

import org.springframework.stereotype.Service;

/**
 * Coordinates one document upload through the configured storage port.
 *
 * <p>The service does not know about multipart requests or DMS wire models.</p>
 */
@Service
public final class UploadDocumentService {

    private final DocumentStoragePort storagePort;

    public UploadDocumentService(DocumentStoragePort storagePort) {
        this.storagePort = storagePort;
    }

    public DocumentUploadResult upload(UploadDocumentCommand command) {
        StoredDocument storedDocument = storagePort.store(command);

        return new DocumentUploadResult(
                storedDocument.documentId(),
                command.documentType(),
                command.originalFileName(),
                command.contentType(),
                storedDocument.sizeBytes(),
                storedDocument.checksumSha256(),
                storedDocument.storedAt(),
                command.correlationId(),
                command.requestTime()
        );
    }
}
