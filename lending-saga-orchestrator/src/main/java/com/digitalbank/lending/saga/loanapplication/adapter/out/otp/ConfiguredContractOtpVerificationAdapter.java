package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import org.springframework.stereotype.Component;

/**
 * Verifies contract OTP values against a deterministic environment fixture.
 *
 * <p>This MVP adapter performs no network call and stores no verification
 * attempt. Production must keep the default mode disabled until a real OTP
 * provider and its security controls are designed.</p>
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
     * Compares the presented value without returning early on the first different byte.
     *
     * <p>The request bytes are cleared after comparison. The configured bytes
     * stay private for the lifetime of the application and are never logged.</p>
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
