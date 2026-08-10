package com.digitalbank.lending.saga.underwriting.application.port.out;

/**
 * Defines safe, sanitized error codes for operational failures during provider integration.
 *
 * <p><b>Operational Guardrail:</b> These error codes represent internal technical issues
 * (such as authentication, token, or request build failures). They mark an execution as
 * {@code OPERATIONAL_FAILED} without fabricating a business credit rejection for the customer.</p>
 */
public enum UnderwritingProviderErrorCode {

    /** Failed to obtain an M2M service token from Keycloak / Identity Provider. */
    SERVICE_TOKEN_UNAVAILABLE,

    /** The provider rejected request authentication or authorization (e.g., HTTP 401/403 or gRPC UNAUTHENTICATED). */
    PROVIDER_AUTHENTICATION_FAILED,

    /** The provider rejected the request payload or path (e.g., HTTP 400/404/409 or gRPC INVALID_ARGUMENT). */
    PROVIDER_REQUEST_REJECTED,

    /** An internal client, request mapping, or local configuration error occurred before/during the call. */
    PROVIDER_CLIENT_FAILURE
}