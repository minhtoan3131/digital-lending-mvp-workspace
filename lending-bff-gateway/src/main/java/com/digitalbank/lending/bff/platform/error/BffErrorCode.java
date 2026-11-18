package com.digitalbank.lending.bff.platform.error;

public enum BffErrorCode {

    UNAUTHORIZED,

    FORBIDDEN,

    INVALID_REQUEST,

    INTERNAL_ERROR,

    DOWNSTREAM_UNAVAILABLE,

    REQUEST_VALIDATION_FAILED,

    REQUEST_UNKNOWN_FIELD,

    DOCUMENT_TOO_LARGE,

    DOCUMENT_TYPE_NOT_SUPPORTED,

    SERVICE_TEMPORARILY_UNAVAILABLE,

    UPSTREAM_TIMEOUT,

    IDEMPOTENCY_KEY_REQUIRED,

    /**
     * The idempotency key is not a canonical UUID v4.
     */
    IDEMPOTENCY_KEY_INVALID,

    IDEMPOTENCY_REQUEST_IN_PROGRESS,

    /**
     * The idempotency key was already used with different business data.
     */
    IDEMPOTENCY_PAYLOAD_CONFLICT,

    /**
     * No valid customer authentication on the read and sign APIs (they do not use {@code
     * UNAUTHORIZED}).
     */
    AUTHENTICATION_REQUIRED,

    /**
     * The required scope is missing on the read and sign APIs (they do not use {@code FORBIDDEN}).
     */
    ACCESS_DENIED,

    /**
     * The application does not exist or belongs to another customer.
     */
    RESOURCE_NOT_FOUND,

    /**
     * The application state or signed version does not allow this operation.
     */
    APPLICATION_STATE_CONFLICT,

    /**
     * Another request changed the application before this update finished.
     */
    CONCURRENT_UPDATE_CONFLICT,

    /**
     * The OTP format is valid but it could not be verified.
     */
    OTP_VERIFICATION_FAILED,

    /**
     * The confirmed amount is not the approved amount.
     */
    DISBURSEMENT_CONFIRMATION_INVALID,

    /**
     * An unexpected failure. The response has no private error details.
     */
    INTERNAL_PROCESSING_ERROR,


}