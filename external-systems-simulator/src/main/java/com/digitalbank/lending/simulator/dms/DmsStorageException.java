package com.digitalbank.lending.simulator.dms;

/**
 * The storage workflow could not give a complete, durable result.
 */
public class DmsStorageException extends RuntimeException {

    public DmsStorageException(String message) {
        super(message);
    }

    public DmsStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
