package com.digitalbank.lending.saga.platform.error;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Creates standard API error responses for Saga.
 *
 * <p>This factory converts a {@link SagaErrorCode} and a correlation ID into
 * an {@link ApiErrorResponse}.
 *
 * <p>It uses the shared {@link Clock} so tests can replace time with a fixed
 * value and assert the response timestamp.
 *
 * <p>This class does not read raw exceptions. It only uses safe error codes
 * and safe messages from {@link SagaErrorCode}.
 */
@Component
public class SagaApiErrorResponseFactory {

    private final Clock clock;

    /**
     * Creates the factory with the shared Saga clock.
     *
     * @param clock the clock used to create response timestamps
     */
    public SagaApiErrorResponseFactory(Clock clock) {
        this.clock = clock;
    }

    /**
     * Creates a standard error response.
     *
     * <p>The response contains the error code, safe message, retryable flag,
     * empty details, correlation ID, and current timestamp.
     *
     * @param code the Saga error code
     * @param correlationId the request correlation ID
     * @return the API error response
     */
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