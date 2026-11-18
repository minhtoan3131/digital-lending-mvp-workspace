package com.digitalbank.lending.saga.underwriting.application.port.out;

/**
 * Safe error codes for technical failures in provider calls. They mark an execution as
 * {@code OPERATIONAL_FAILED} without making a false credit rejection.
 */
public enum UnderwritingProviderErrorCode {

    /**
     * No service token could be obtained from the identity provider.
     */
    SERVICE_TOKEN_UNAVAILABLE,

    /**
     * The provider rejected authentication or authorization (HTTP 401/403, gRPC UNAUTHENTICATED).
     */
    PROVIDER_AUTHENTICATION_FAILED,

    /**
     * The provider rejected the request (HTTP 400/404/409, gRPC INVALID_ARGUMENT).
     */
    PROVIDER_REQUEST_REJECTED,

    /**
     * A client, mapping or configuration error happened before or during the call.
     */
    PROVIDER_CLIENT_FAILURE
}