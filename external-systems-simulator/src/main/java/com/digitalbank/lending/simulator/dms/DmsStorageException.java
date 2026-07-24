package com.digitalbank.lending.simulator.dms;

public class DmsStorageException extends RuntimeException {

    public DmsStorageException(String message) {
        super(message);
    }

    public DmsStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
