package com.digitalbank.lending.saga.platform.security.m2m;

/**
 * Signals that the identity provider could not issue a usable service token.
 */
public final class ServiceTokenUnavailableException extends RuntimeException {

    public ServiceTokenUnavailableException(String message) {
        super(message);
    }

    public ServiceTokenUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

