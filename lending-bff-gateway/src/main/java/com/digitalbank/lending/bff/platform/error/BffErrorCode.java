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



}