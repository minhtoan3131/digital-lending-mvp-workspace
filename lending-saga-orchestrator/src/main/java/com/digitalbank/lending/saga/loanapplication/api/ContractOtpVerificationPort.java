package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Verifies the transient OTP presented for contract signing.
 *
 * <p>Implementations must not persist, cache, or log the presented OTP.</p>
 */
public interface ContractOtpVerificationPort {

    /**
     * Checks one structurally valid OTP.
     *
     * @param otpCode six-digit OTP that exists only for the current request
     * @return {@code true} when the OTP is accepted; {@code false} when it is rejected
     * @throws ContractOtpVerificationUnavailableException when verification is disabled
     */
    boolean verify(String otpCode);
}
