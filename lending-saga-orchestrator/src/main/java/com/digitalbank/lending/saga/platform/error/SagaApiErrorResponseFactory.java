package com.digitalbank.lending.saga.platform.error;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Creates standard API error responses from a {@link SagaErrorCode} and a correlation ID.
 *
 * <p>It uses the shared {@link Clock} so tests can fix the timestamp. It never reads raw
 * exceptions.</p>
 */
@Component
public class SagaApiErrorResponseFactory {

    private final Clock clock;

    public SagaApiErrorResponseFactory(Clock clock) {
        this.clock = clock;
    }

    public ApiErrorResponse create(SagaErrorCode code, String correlationId) {
        return new ApiErrorResponse(
                new ApiErrorResponse.ApiError(
                        code.name(),
                        code.message(),
                        code.retryable(),
                        List.of()
                ),
                new ApiErrorResponse.ApiErrorMeta(
                        correlationId,
                        Instant.now(clock)
                )
        );
    }
}