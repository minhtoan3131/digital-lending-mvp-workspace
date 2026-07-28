package com.digitalbank.lending.saga.idempotency.api;

/**
 * Lists client commands that require durable idempotency.
 *
 * <p>The operation type is part of the logical key. Therefore, the same client
 * UUID may be used for two different operations without creating a conflict.</p>
 */
public enum IdempotencyOperationType {
    SUBMIT_APPLICATION,
    CONFIRM_DISBURSEMENT
}
