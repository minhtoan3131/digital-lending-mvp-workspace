package com.digitalbank.lending.saga.platform.error;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(
        ApiError error,
        ApiErrorMeta meta
) {

    public record ApiError(
            String code,
            String message,
            boolean retryable,
            List<ApiErrorDetail> details
    ) {
    }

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
