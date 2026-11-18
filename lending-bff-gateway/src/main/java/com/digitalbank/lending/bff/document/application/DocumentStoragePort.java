package com.digitalbank.lending.bff.document.application;

/**
 * Application port for storing a document outside the BFF. It is synchronous: an implementation
 * must
 * read the content before it returns, because the stream may belong to the current HTTP request.
 */
@FunctionalInterface
public interface DocumentStoragePort {

    /**
     * @throws DocumentStorageTimeoutException when storage does not respond in time
     * @throws DocumentStorageUnavailableException when storage rejects the upload or returns an
     *     unusable response
     */
    StoredDocument store(UploadDocumentCommand command);
}
