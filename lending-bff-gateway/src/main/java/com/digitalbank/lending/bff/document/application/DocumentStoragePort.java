package com.digitalbank.lending.bff.document.application;

/**
 * Stores a document outside the BFF application core.
 */
@FunctionalInterface
public interface DocumentStoragePort {

    StoredDocument store(UploadDocumentCommand command);
}
