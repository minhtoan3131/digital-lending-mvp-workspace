package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import org.springframework.stereotype.Component;

/**
 * Verifies contract OTP values against a fixed value from the environment.
 *
 * <p>This MVP adapter makes no network call. Production must keep the default mode disabled until
 * a real OTP provider is designed.</p>
 */
@Component
final class ConfiguredContractOtpVerificationAdapter implements ContractOtpVerificationPort {

    private final ContractOtpVerificationProperties.Mode mode;
    private final byte[] expectedOtp;

    ConfiguredContractOtpVerificationAdapter(ContractOtpVerificationProperties properties) {
        this.mode = properties.mode();
        this.expectedOtp = properties.fixtureCode().getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Compares without returning early on the first different byte. The request bytes are cleared
     * after the comparison.
     */
    @Override
    public boolean verify(String otpCode) {
        if (mode == ContractOtpVerificationProperties.Mode.DISABLED) {
            throw new ContractOtpVerificationUnavailableException();
        }
        if (otpCode == null) {
            return false;
        }

        byte[] actualOtp = otpCode.getBytes(StandardCharsets.US_ASCII);
        try {
            return MessageDigest.isEqual(expectedOtp, actualOtp);
        } finally {
            Arrays.fill(actualOtp, (byte) 0);
        }
    }
}
