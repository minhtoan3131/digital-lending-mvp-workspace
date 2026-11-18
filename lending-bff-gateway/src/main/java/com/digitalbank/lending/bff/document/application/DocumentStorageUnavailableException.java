package com.digitalbank.lending.bff.document.application;

public final class DocumentStorageUnavailableException
        extends RuntimeException {

    public DocumentStorageUnavailableException() {
        super("Document storage is unavailable");
    }

    public DocumentStorageUnavailableException(Throwable cause) {
        super("Document storage is unavailable", cause);
    }
}
