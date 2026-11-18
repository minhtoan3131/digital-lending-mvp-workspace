package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The MVP contract OTP mode and fixed value.
 *
 * <p>The fixed value is allowed only in {@link Mode#CONFIGURED_FIXTURE}. {@code toString()} hides
 * it.</p>
 */
@ConfigurationProperties(prefix = "digital-lending.saga.contract-signing.otp")
public record ContractOtpVerificationProperties(Mode mode, String fixtureCode) {

    private static final Pattern OTP_PATTERN = Pattern.compile("^[0-9]{6}$");

    public ContractOtpVerificationProperties {
        fixtureCode = fixtureCode == null ? "" : fixtureCode;
    }

    public void validate() {
        if (mode == null) {
            throw new IllegalStateException("contract-signing.otp.mode must be configured");
        }
        if (mode == Mode.DISABLED && !fixtureCode.isEmpty()) {
            throw new IllegalStateException(
                    "contract-signing.otp.fixture-code must be empty when mode is DISABLED");
        }
        if (mode == Mode.CONFIGURED_FIXTURE && !OTP_PATTERN.matcher(fixtureCode).matches()) {
            throw new IllegalStateException(
                    "contract-signing.otp.fixture-code must contain exactly six digits");
        }
    }

    @Override
    public String toString() {
        return "ContractOtpVerificationProperties[mode=" + mode
                + ", fixtureCode=REDACTED]";
    }

    public enum Mode {
        DISABLED,
        CONFIGURED_FIXTURE
    }
}
