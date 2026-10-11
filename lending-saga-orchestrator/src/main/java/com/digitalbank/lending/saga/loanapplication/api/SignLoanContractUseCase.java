package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Signs an approved loan contract or replays its existing same-version result.
 */
public interface SignLoanContractUseCase {

    /**
     * Applies the complete ownership, state, replay, OTP, and concurrency rules.
     *
     * @param command validated signing input and trusted customer identity
     * @return persisted first-sign or same-version replay result
     */
    SignLoanContractResult sign(SignLoanContractCommand command);
}
