package com.digitalbank.lending.saga.platform.error;

import java.time.Instant;
import java.util.List;

/**
 * The standard error response returned by Saga APIs.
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
 * <p>It must not expose tokens, secrets, request bodies, SQL details, stack traces or raw exception
 * messages.</p>
 */
public record ApiErrorResponse(
        ApiError error,
        ApiErrorMeta meta
) {

    /**
     * @param retryable whether the caller may retry the same logical request
     */
    public record ApiError(
            String code,
            String message,
            boolean retryable,
            List<ApiErrorDetail> details
    ) {
    }

    /**
     * The detail must not contain the rejected value. It may be sensitive.
     */
    public record ApiErrorDetail(
            String field,
            String reason
    ) {
    }

    public record ApiErrorMeta(
            String correlationId,
            Instant timestamp
    ) {
    }
}