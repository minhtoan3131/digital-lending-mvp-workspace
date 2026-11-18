package com.digitalbank.lending.saga.platform.runtime;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Runtime settings for Saga idempotency responses.
 *
 * <p>The retry delay is only an HTTP hint for a duplicate request that finds a PROCESSING record.
 * It does not control a retry job.</p>
 */
@Validated
@ConfigurationProperties(prefix = "digital-lending.saga.idempotency")
public record SagaIdempotencyProperties(
        @Min(1)
        @Max(300)
        int requestInProgressRetryAfterSeconds
) {
}

