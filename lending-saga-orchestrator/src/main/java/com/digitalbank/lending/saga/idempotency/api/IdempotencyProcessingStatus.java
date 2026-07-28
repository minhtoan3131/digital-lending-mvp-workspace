package com.digitalbank.lending.saga.idempotency.api;

/**
 * Describes the durable processing state of one logical client command.
 *
 * <p>This state belongs to request admission and replay. It must not be used
 * as the business status of a loan application.</p>
 */
public enum IdempotencyProcessingStatus {
    PROCESSING,
    COMPLETED,
    FAILED
}
