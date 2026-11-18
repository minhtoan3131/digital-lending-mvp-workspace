package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * The BFF cannot get a service token. It keeps the target service for logs.
 * The message must never contain the access token, the client secret or other sensitive values.
 */

public final class ServiceTokenUnavailableException extends RuntimeException {

    private final ServiceTokenTarget target;

    public ServiceTokenUnavailableException(ServiceTokenTarget target, String message) {
        super(message);
        this.target = target;
    }

    public ServiceTokenUnavailableException(
            ServiceTokenTarget target,
            String message,
            Throwable cause) {
        super(message, cause);
        this.target = target;
    }

    public ServiceTokenTarget target() {
        return target;
    }
}