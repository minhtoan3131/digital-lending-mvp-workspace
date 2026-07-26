package com.digitalbank.lending.bff.document.application;

import org.springframework.stereotype.Service;

/**
 * Coordinates one document upload through the configured storage port.
 *
 * <p>The service contains no Spring MVC or DMS wire types. It combines
 * authoritative storage data with the accepted request data without
 * persisting a separate BFF document record.</p>
 */
@Service
public final class UploadDocumentService {

    private final DocumentStoragePort storagePort;

    public UploadDocumentService(DocumentStoragePort storagePort) {
        this.storagePort = storagePort;
    }

    /**
     * Stores the document and composes the application result.
     *
     * @param command validated upload data
     * @return request data combined with authoritative storage data
     * @throws DocumentStorageTimeoutException when storage does not respond in time
     * @throws DocumentStorageUnavailableException when storage cannot safely
     *         confirm the upload
     */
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
