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
     * Used when submit request fields or trusted headers are invalid.
     */
    REQUEST_VALIDATION_FAILED("The request is invalid.", false),

    /**
     * Used when strict JSON contains a field outside the contract.
     */
    REQUEST_UNKNOWN_FIELD("The request contains an unsupported field.", false),

    /**
     * Used when the required idempotency header is missing.
     */
    IDEMPOTENCY_KEY_REQUIRED("The idempotency key is required.", false),

    /**
     * Used when the idempotency header is not a canonical UUID v4.
     */
    IDEMPOTENCY_KEY_INVALID("The idempotency key is invalid.", false),

    /**
     * Used when the same logical request is still processing.
     */
    IDEMPOTENCY_REQUEST_IN_PROGRESS(
            "The idempotent request is still being processed.",
            true
    ),

    /**
     * Used when an idempotency key is reused with another payload.
     */
    IDEMPOTENCY_PAYLOAD_CONFLICT(
            "The idempotency key was used with different data.",
            false
    ),

    /**
     * Used when Saga cannot safely complete or replay a command.
     */
    INTERNAL_PROCESSING_ERROR(
            "The system cannot process the request.",
            true
    ),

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