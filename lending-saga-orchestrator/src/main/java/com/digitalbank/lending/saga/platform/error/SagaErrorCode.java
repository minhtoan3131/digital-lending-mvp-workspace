package com.digitalbank.lending.saga.platform.error;

/**
 * Error codes returned by Saga APIs. Each has a safe default message and a retryable flag.
 *
 * <p>Messages must not contain raw exception text, stack traces, tokens, secrets, SQL errors or
 * downstream error details.</p>
 */
public enum SagaErrorCode {

    UNAUTHORIZED("Unauthorized.", false),

    FORBIDDEN("Forbidden.", false),

    INVALID_REQUEST("Invalid request.", false),

    CONCURRENT_UPDATE("Concurrent update detected.", false),

    PERSISTENCE_ERROR("Persistence error.", false),

    REQUEST_VALIDATION_FAILED("The request is invalid.", false),

    REQUEST_UNKNOWN_FIELD("The request contains an unsupported field.", false),

    IDEMPOTENCY_KEY_REQUIRED("The idempotency key is required.", false),

    IDEMPOTENCY_KEY_INVALID("The idempotency key is invalid.", false),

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
     * Used when the Saga cannot safely complete or replay a command.
     */
    INTERNAL_PROCESSING_ERROR(
            "The system cannot process the request.",
            true
    ),

    AUTHENTICATION_REQUIRED("Authentication is required.", false),

    ACCESS_DENIED("Access is denied.", false),

    /**
     * Same code for a missing application and an ownership mismatch.
     */
    RESOURCE_NOT_FOUND("The requested resource was not found.", false),

    APPLICATION_STATE_CONFLICT(
            "The application is not in a valid state for this operation.", false),

    /**
     * The confirmed amount is not the approved amount.
     */
    DISBURSEMENT_CONFIRMATION_INVALID("The disbursement confirmation is not valid.", false),

    /**
     * The caller may reload the state and try again.
     */
    CONCURRENT_UPDATE_CONFLICT("The application was updated by another request.", true),

    /**
     * Never includes the presented OTP or the configured fixture.
     */
    OTP_VERIFICATION_FAILED("The OTP could not be verified.", false),

    SERVICE_TEMPORARILY_UNAVAILABLE("The service is temporarily unavailable.", true),

    INTERNAL_ERROR("Internal error.", false);

    private final String message;
    private final boolean retryable;

    SagaErrorCode(String message, boolean retryable) {
        this.message = message;
        this.retryable = retryable;
    }

    public String message() {
        return message;
    }

    public boolean retryable() {
        return retryable;
    }
}