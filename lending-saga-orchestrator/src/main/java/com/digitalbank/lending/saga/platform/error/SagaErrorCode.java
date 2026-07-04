package com.digitalbank.lending.saga.platform.error;

/**
 * Defines the basic error codes returned by Saga foundation error handling.
 *
 * <p>These codes are used for technical and security errors in the current
 * phase. They give each error a safe default message and a retryable flag.
 *
 * <p>The messages are safe to return in API error responses. They must not
 * contain raw exception text, stack traces, tokens, secrets, SQL errors, or
 * downstream error details.
 *
 * <p>This enum is not the full business error dictionary for the whole MVP.
 */
public enum SagaErrorCode {

    /**
     * Used when the request has no valid authentication.
     */
    UNAUTHORIZED("Unauthorized.", false),

    /**
     * Used when the request is authenticated but not allowed.
     */
    FORBIDDEN("Forbidden.", false),

    /**
     * Used when the request is not valid.
     */
    INVALID_REQUEST("Invalid request.", false),

    /**
     * Used when optimistic locking rejects a stale update.
     */
    CONCURRENT_UPDATE("Concurrent update detected.", false),

    /**
     * Used when Saga cannot complete a persistence operation.
     */
    PERSISTENCE_ERROR("Persistence error.", false),

    /**
     * Used for unexpected internal errors.
     */
    INTERNAL_ERROR("Internal error.", false);

    private final String message;
    private final boolean retryable;

    SagaErrorCode(String message, boolean retryable) {
        this.message = message;
        this.retryable = retryable;
    }

    /**
     * Returns the safe default message for this error code.
     *
     * @return the safe error message
     */
    public String message() {
        return message;
    }

    /**
     * Returns whether the caller may retry the same request.
     *
     * @return {@code true} when the error is retryable
     */
    public boolean retryable() {
        return retryable;
    }
}