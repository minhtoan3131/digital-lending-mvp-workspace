package com.digitalbank.lending.bff.document.application;

/**
 * Signals that document storage cannot safely complete the upload.
 */
public final class DocumentStorageUnavailableException
        extends RuntimeException {

    public DocumentStorageUnavailableException() {
        super("Document storage is unavailable");
    }

    public DocumentStorageUnavailableException(Throwable cause) {
        super("Document storage is unavailable", cause);
    }
}
