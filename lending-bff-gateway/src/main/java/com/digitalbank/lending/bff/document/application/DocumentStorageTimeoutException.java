package com.digitalbank.lending.bff.document.application;

public final class DocumentStorageTimeoutException
        extends RuntimeException {

    public DocumentStorageTimeoutException() {
        super("Document storage timed out");
    }
}
