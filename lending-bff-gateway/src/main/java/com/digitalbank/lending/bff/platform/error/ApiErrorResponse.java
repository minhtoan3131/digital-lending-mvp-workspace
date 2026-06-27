package com.digitalbank.lending.bff.platform.error;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(
        ErrorBody error,
        Meta meta
) {
    public static ApiErrorResponse of(
            String code,
            String message,
            boolean retryable,
            List<ErrorDetail> details,
            String correlationId,
            Instant timestamp
    ) {
        return new ApiErrorResponse(
                new ErrorBody(code, message, retryable, details == null ? List.of() : List.copyOf(details)),
                new Meta(correlationId, timestamp)
        );
    }

    public record ErrorBody(
            String code,
            String message,
            boolean retryable,
            List<ErrorDetail> details
    ) {
    }

    public record ErrorDetail(
            String field,
            String reason,
            String message
    ) {
    }

    public record Meta(
            String correlationId,
            Instant timestamp
    ) {
    }
}