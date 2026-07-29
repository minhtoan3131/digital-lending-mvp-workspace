package com.digitalbank.lending.saga.platform.error;

import java.time.Instant;
import java.util.List;

/**
 * Defines the standard error response returned by Saga APIs.
 *
 * <p>The response has the following JSON structure:</p>
 *
 * <pre>{@code
 * {
 *   "error": {
 *     "code": "IDEMPOTENCY_PAYLOAD_CONFLICT",
 *     "message": "The idempotency key was used with different data.",
 *     "retryable": false,
 *     "details": []
 *   },
 *   "meta": {
 *     "correlationId": "11111111-1111-4111-8111-111111111111",
 *     "timestamp": "2026-07-29T10:15:30Z"
 *   }
 * }
 * }</pre>
 *
 * <p>The response contains only safe information. It must not expose tokens,
 * secrets, request bodies, SQL details, constraint names, stack traces, or
 * raw exception messages.</p>
 *
 * @param error safe machine-readable error information
 * @param meta metadata for tracing the current request
 */
public record ApiErrorResponse(
        ApiError error,
        ApiErrorMeta meta
) {

    /**
     * Describes the error returned to the API caller.
     *
     * @param code stable machine-readable error code
     * @param message safe human-readable message
     * @param retryable whether the caller may retry the same logical request
     * @param details safe field-level details, or an empty list
     */
    public record ApiError(
            String code,
            String message,
            boolean retryable,
            List<ApiErrorDetail> details
    ) {
    }

    /**
     * Describes one safe field-level validation error.
     *
     * <p>The detail must not contain the rejected value because it may contain
     * customer or security-sensitive data.</p>
     *
     * @param field request field that failed validation
     * @param reason safe reason explaining why the field was rejected
     */
    public record ApiErrorDetail(
            String field,
            String reason
    ) {
    }

    /**
     * Holds request tracing information for the error response.
     *
     * <p>The correlation ID belongs to the current request. The timestamp is
     * serialized as an ISO-8601 UTC value by Jackson.</p>
     *
     * @param correlationId correlation ID of the current request
     * @param timestamp time when the error response was created
     */
    public record ApiErrorMeta(
            String correlationId,
            Instant timestamp
    ) {
    }
}