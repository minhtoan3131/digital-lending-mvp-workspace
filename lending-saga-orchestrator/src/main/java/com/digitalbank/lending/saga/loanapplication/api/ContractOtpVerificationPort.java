package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Verifies the OTP presented for contract signing.
 *
 * <p>Implementations must not store, cache or log the OTP.</p>
 */
public interface ContractOtpVerificationPort {

    /**
     * @throws ContractOtpVerificationUnavailableException when verification is disabled
     */
    boolean verify(String otpCode);
}
