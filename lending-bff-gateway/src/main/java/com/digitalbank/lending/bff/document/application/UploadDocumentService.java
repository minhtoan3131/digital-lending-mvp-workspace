package com.digitalbank.lending.bff.document.application;

import org.springframework.stereotype.Service;

/**
 * Runs one document upload through the storage port and combines the storage data with the request
 * data. It does not save a separate BFF document record.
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
