package com.digitalbank.lending.saga.idempotency.api;

/**
 * Client commands that need durable idempotency.
 *
 * <p>The type is part of the logical key, so one client UUID can be used for two different
 * operations.</p>
 */
public enum IdempotencyOperationType {
    SUBMIT_APPLICATION,
    CONFIRM_DISBURSEMENT
}
