package com.digitalbank.lending.bff.document.application;

/**
 * Signals that document storage did not respond within the allowed time.
 */
public final class DocumentStorageTimeoutException
        extends RuntimeException {

    public DocumentStorageTimeoutException() {
        super("Document storage timed out");
    }
}
