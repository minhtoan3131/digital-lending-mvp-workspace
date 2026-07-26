package com.digitalbank.lending.bff.document.application;

/**
 * Defines the application boundary for storing a document outside the BFF.
 *
 * <p>The port is synchronous. An implementation must consume the command
 * content before returning because the stream may belong to the current HTTP
 * request.</p>
 */
@FunctionalInterface
public interface DocumentStoragePort {

    /**
     * Stores one validated document and returns authoritative storage data.
     *
     * @param command validated upload data and a lazy content stream
     * @return the document data confirmed by storage
     * @throws DocumentStorageTimeoutException when storage does not respond in time
     * @throws DocumentStorageUnavailableException when storage rejects the upload
     *         or returns an unusable response
     */
    StoredDocument store(UploadDocumentCommand command);
}
