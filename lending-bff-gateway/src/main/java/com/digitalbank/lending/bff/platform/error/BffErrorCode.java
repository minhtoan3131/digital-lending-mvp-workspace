package com.digitalbank.lending.bff.platform.error;

public enum BffErrorCode {

    /**
     * The request has no valid authentication.
     */
    UNAUTHORIZED,

    /**
     * The request is authenticated but not allowed.
     */
    FORBIDDEN,

    /**
     * The request is not valid.
     */
    INVALID_REQUEST,

    /**
     * The BFF cannot handle the request because of an internal error.
     */
    INTERNAL_ERROR,

    /**
     * A downstream service is not available.
     */
    DOWNSTREAM_UNAVAILABLE,

    /**
     * The public request failed structural or field validation.
     */
    REQUEST_VALIDATION_FAILED,

    /**
     * The public request contains a field that is not supported.
     */
    REQUEST_UNKNOWN_FIELD,

    /**
     * The uploaded document is larger than the allowed limit.
     */
    DOCUMENT_TOO_LARGE,

    /**
     * The declared document content type is not supported.
     */
    DOCUMENT_TYPE_NOT_SUPPORTED,

    /**
     * A required service is temporarily unavailable.
     */
    SERVICE_TEMPORARILY_UNAVAILABLE,

    /**
     * An upstream service did not respond within the allowed time.
     */
    UPSTREAM_TIMEOUT,

    /**
     * The required idempotency key is missing.
     */
    IDEMPOTENCY_KEY_REQUIRED,

    /**
     * The idempotency key is not a canonical UUID v4.
     */
    IDEMPOTENCY_KEY_INVALID,

    /**
     * The same idempotent request is still being processed.
     */
    IDEMPOTENCY_REQUEST_IN_PROGRESS,

    /**
     * The idempotency key was already used with different business data.
     */
    IDEMPOTENCY_PAYLOAD_CONFLICT,

    /**
     * The caller has no valid customer authentication on the read/sign APIs.
     */
    AUTHENTICATION_REQUIRED,

    /**
     * The caller does not have the required scope on the read/sign APIs.
     */
    ACCESS_DENIED,

    /**
     * The application is missing or belongs to another customer.
     */
    RESOURCE_NOT_FOUND,

    /**
     * The application state or signed version does not allow this operation.
     */
    APPLICATION_STATE_CONFLICT,

    /**
     * Another request changed the application before this update completed.
     */
    CONCURRENT_UPDATE_CONFLICT,

    /**
     * The OTP has a valid format but could not be verified.
     */
    OTP_VERIFICATION_FAILED,

    /**
     * An unexpected BFF failure is returned without private error details.
     */
    INTERNAL_PROCESSING_ERROR,


}