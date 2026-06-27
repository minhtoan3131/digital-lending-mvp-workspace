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
    DOWNSTREAM_UNAVAILABLE
}