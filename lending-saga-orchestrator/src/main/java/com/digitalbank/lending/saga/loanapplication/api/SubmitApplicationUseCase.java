package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Accepts one canonical loan application submit command.
 *
 * <p>The implementation owns durable idempotency and the local transaction. HTTP adapters must call
 * this boundary, not repositories.</p>
 */
public interface SubmitApplicationUseCase {

    SubmitApplicationResult submit(SubmitApplicationCommand command);
}

