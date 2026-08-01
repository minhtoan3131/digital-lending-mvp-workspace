package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * Signals that the BFF cannot get a service token.
 *
 * <p>This exception is used when the BFF needs a machine-to-machine token
 * for a downstream service, but the token cannot be created or loaded.
 *
 * <p>The exception keeps the target service, so logs and error handling can
 * know which downstream token failed.
 *
 * <p>This exception must not contain the raw access token, client secret,
 * or other sensitive values in its message.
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