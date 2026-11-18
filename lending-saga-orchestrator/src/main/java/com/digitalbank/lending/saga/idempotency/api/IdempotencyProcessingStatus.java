package com.digitalbank.lending.saga.idempotency.api;

/**
 * Processing state of one logical client command. It is not the business status of a loan
 * application.
 */
public enum IdempotencyProcessingStatus {
    PROCESSING,
    COMPLETED,
    FAILED
}
