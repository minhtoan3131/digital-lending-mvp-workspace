package com.digitalbank.lending.saga.idempotency.api;

/**
 * Indicates that a durable terminal record cannot be replayed safely.
 *
 * <p>This exception protects fail-closed behavior. Callers must not rebuild a
 * response from current business state when the stable snapshot is invalid.</p>
 */
public final class IdempotencyReplayUnavailableException extends RuntimeException {

    public IdempotencyReplayUnavailableException(String message) {
        super(message);
    }

    public IdempotencyReplayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

