package com.digitalbank.lending.saga.idempotency.api;

/**
 * A terminal record cannot be replayed safely.
 *
 * <p>Do not rebuild a response from current business state when the snapshot is invalid.</p>
 */
public final class IdempotencyReplayUnavailableException extends RuntimeException {

    public IdempotencyReplayUnavailableException(String message) {
        super(message);
    }

    public IdempotencyReplayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

