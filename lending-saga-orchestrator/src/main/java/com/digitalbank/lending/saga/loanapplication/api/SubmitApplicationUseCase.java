package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Accepts one canonical loan application submit command.
 *
 * <p>The implementation owns durable idempotency and the local transaction.
 * HTTP adapters must call this boundary instead of persistence repositories.</p>
 */
public interface SubmitApplicationUseCase {

    /**
     * Creates or replays one logical submit command.
     *
     * @param command validated command with trusted customer identity
     * @return original or replayed acceptance
     */
    SubmitApplicationResult submit(SubmitApplicationCommand command);
}

