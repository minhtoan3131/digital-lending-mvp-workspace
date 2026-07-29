package com.digitalbank.lending.saga.platform.runtime;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Holds runtime settings for Saga idempotency responses.
 *
 * <p>The retry delay is an HTTP hint for a duplicate request that finds a
 * durable PROCESSING record. It does not control a background retry job.</p>
 *
 * @param requestInProgressRetryAfterSeconds positive Retry-After value
 */
@Validated
@ConfigurationProperties(prefix = "digital-lending.saga.idempotency")
public record SagaIdempotencyProperties(
        @Min(1)
        @Max(300)
        int requestInProgressRetryAfterSeconds
) {
}

