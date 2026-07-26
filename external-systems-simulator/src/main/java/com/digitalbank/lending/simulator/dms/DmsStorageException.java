package com.digitalbank.lending.simulator.dms;

/**
 * Signals that the DMS storage workflow could not produce a complete durable
 * outcome.
 */
public class DmsStorageException extends RuntimeException {

    public DmsStorageException(String message) {
        super(message);
    }

    public DmsStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
