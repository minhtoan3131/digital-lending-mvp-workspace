package com.digitalbank.lending.saga.idempotency.api;

/**
 * Lists durable resource types linked to idempotent client commands.
 *
 * <p>The stored type tells replay and recovery code how to interpret the
 * resource ID without exposing a persistence entity.</p>
 */
public enum IdempotencyResourceType {
    LOAN_APPLICATION,
    DISBURSEMENT_TRANSACTION
}
